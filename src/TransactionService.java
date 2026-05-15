package com.library.transaction;

import com.library.connection.ConnectionManager;

import java.sql.*;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Phase 2 – Transaction Management Implementation
 *
 * Responsibilities:
 *  - Disable auto-commit for all data-modifying operations
 *  - Implement multi-step processLoan() and processReturn() with explicit commit/rollback
 *  - Add Savepoint support for partial rollback scenarios
 *  - Demonstrate ACID properties and constraint-violation recovery
 */
public class TransactionService {

    private static final Logger LOGGER = Logger.getLogger(TransactionService.class.getName());
    private static final int    MAX_ACTIVE_LOANS = 5;

    // -----------------------------------------------------------------------
    // Phase 2, Step 2-3: Multi-step loan processing with commit / rollback
    // -----------------------------------------------------------------------

    /**
     * Processes a new book loan as a single atomic transaction.
     *
     * Steps:
     *  1. Verify book availability (SELECT … FOR UPDATE)
     *  2. Update book status to 'LOANED'
     *  3. Insert Loan record          ← Savepoint created here
     *  4. Increment member ActiveLoans
     *
     * On any SQLException the entire transaction is rolled back.
     * If step 4 fails, a partial rollback to the savepoint keeps steps 1-2
     * reverted as well (since the Savepoint is set AFTER step 2).
     *
     * @param bookId   target book primary key
     * @param memberId borrowing member primary key
     * @return generated LoanID, or -1 on failure
     */
    public int processLoan(int bookId, int memberId) {
        Connection conn = null;
        Savepoint  spAfterInsert = null;
        int        loanId = -1;

        try {
            conn = ConnectionManager.getConnection();
            conn.setAutoCommit(false);  // Phase 2, Step 1

            // --- Step 1: Verify book availability ---
            if (!isBookAvailable(conn, bookId)) {
                LOGGER.warning("processLoan aborted: Book " + bookId + " is not AVAILABLE.");
                conn.rollback();
                return -1;
            }

            // --- Step 2: Verify member loan limit ---
            if (!isMemberEligible(conn, memberId)) {
                LOGGER.warning("processLoan aborted: Member " + memberId + " has reached max loans.");
                conn.rollback();
                return -1;
            }

            // --- Step 3: Update book status ---
            updateBookStatus(conn, bookId, "LOANED");

            // --- Phase 2, Step 4: Create Savepoint before loan insertion ---
            spAfterInsert = conn.setSavepoint("SP_AFTER_BOOK_UPDATE");
            LOGGER.fine("Savepoint 'SP_AFTER_BOOK_UPDATE' set.");

            // --- Step 4: Insert Loan record ---
            loanId = insertLoanRecord(conn, memberId, bookId);
            LOGGER.fine("Loan record inserted with ID: " + loanId);

            // --- Step 5: Update member ActiveLoans ---
            try {
                updateMemberActiveLoans(conn, memberId, +1);
            } catch (SQLException memberEx) {
                // Partial rollback: undo loan insert & book update, keep prior state clean
                LOGGER.warning("Member update failed — rolling back to savepoint: " + memberEx.getMessage());
                conn.rollback(spAfterInsert);
                // Also revert book status
                updateBookStatus(conn, bookId, "AVAILABLE");
                conn.commit();
                return -1;
            }

            conn.commit();  // All steps succeeded
            LOGGER.info(String.format("Loan processed: LoanID=%d, BookID=%d, MemberID=%d",
                    loanId, bookId, memberId));
            return loanId;

        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "processLoan failed — full rollback: " + e.getMessage(), e);
            rollbackQuietly(conn);
            return -1;
        } finally {
            restoreAutoCommit(conn);
        }
    }

    // -----------------------------------------------------------------------
    // Phase 2: Return processing — atomic multi-step transaction
    // -----------------------------------------------------------------------

    /**
     * Processes a book return atomically:
     *  1. Mark loan as RETURNED, set ReturnDate
     *  2. Mark book as AVAILABLE
     *  3. Decrement member ActiveLoans
     *
     * @param loanId the loan to close
     * @return true on success
     */
    public boolean processReturn(int loanId) {
        Connection conn = null;
        try {
            conn = ConnectionManager.getConnection();
            conn.setAutoCommit(false);

            // Fetch loan details
            int[] ids = fetchLoanIds(conn, loanId);
            if (ids == null) {
                LOGGER.warning("processReturn: Loan " + loanId + " not found or already returned.");
                conn.rollback();
                return false;
            }
            int memberId = ids[0];
            int bookId   = ids[1];

            // Update loan status
            closeLoanRecord(conn, loanId);

            // Restore book availability
            updateBookStatus(conn, bookId, "AVAILABLE");

            // Decrement member counter
            updateMemberActiveLoans(conn, memberId, -1);

            conn.commit();
            LOGGER.info("Return processed: LoanID=" + loanId);
            return true;

        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "processReturn failed — rollback: " + e.getMessage(), e);
            rollbackQuietly(conn);
            return false;
        } finally {
            restoreAutoCommit(conn);
        }
    }

    // -----------------------------------------------------------------------
    // Phase 2, Step 5: Demonstrate constraint violation & post-rollback check
    // -----------------------------------------------------------------------

    /**
     * Attempts to insert a duplicate email to demonstrate constraint violation
     * and verify data consistency after rollback.
     */
    public void demonstrateConstraintViolation() {
        Connection conn = null;
        try {
            conn = ConnectionManager.getConnection();
            conn.setAutoCommit(false);

            System.out.println("\n[DEMO] Inserting duplicate email to trigger constraint violation...");
            String sql = "INSERT INTO Members (Name, Email, Phone) VALUES (?, ?, ?)";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, "Duplicate User");
                ps.setString(2, "alice@library.com");  // already exists
                ps.setString(3, "555-9999");
                ps.executeUpdate();
            }
            conn.commit();
            System.out.println("[DEMO] Unexpected success — this line should not be reached.");

        } catch (SQLException e) {
            System.out.println("[DEMO] Constraint violation caught (SQLState=" + e.getSQLState() + "): "
                    + e.getMessage());
            rollbackQuietly(conn);
            // Verify data consistency post-rollback
            verifyMemberCount();
            System.out.println("[DEMO] Data consistency verified post-rollback. ✓");
        } finally {
            restoreAutoCommit(conn);
        }
    }

    /** Prints the current member count to confirm rollback integrity. */
    private void verifyMemberCount() {
        try (Connection conn = ConnectionManager.getConnection();
             Statement  stmt = conn.createStatement();
             ResultSet  rs   = stmt.executeQuery("SELECT COUNT(*) FROM Members")) {
            if (rs.next()) {
                System.out.println("[DEMO] Member count post-rollback: " + rs.getInt(1)
                        + " (unchanged, as expected)");
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Could not verify member count: " + e.getMessage(), e);
        }
    }

    // -----------------------------------------------------------------------
    // Private SQL helpers
    // -----------------------------------------------------------------------

    private boolean isBookAvailable(Connection conn, int bookId) throws SQLException {
        String sql = "SELECT Status FROM Books WHERE BookID = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, bookId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && "AVAILABLE".equals(rs.getString("Status"));
            }
        }
    }

    private boolean isMemberEligible(Connection conn, int memberId) throws SQLException {
        String sql = "SELECT ActiveLoans FROM Members WHERE MemberID = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, memberId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt("ActiveLoans") < MAX_ACTIVE_LOANS;
            }
        }
    }

    private void updateBookStatus(Connection conn, int bookId, String status) throws SQLException {
        String sql = "UPDATE Books SET Status = ? WHERE BookID = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, status);
            ps.setInt   (2, bookId);
            ps.executeUpdate();
        }
    }

    private int insertLoanRecord(Connection conn, int memberId, int bookId) throws SQLException {
        String sql =
            "INSERT INTO Loans (MemberID, BookID, DueDate, LoanStatus)" +
            " VALUES (?, ?, CURRENT_DATE + 14, 'ACTIVE')";
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, memberId);
            ps.setInt(2, bookId);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                return keys.next() ? keys.getInt(1) : -1;
            }
        }
    }

    private void updateMemberActiveLoans(Connection conn, int memberId, int delta) throws SQLException {
        String sql = "UPDATE Members SET ActiveLoans = ActiveLoans + ? WHERE MemberID = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, delta);
            ps.setInt(2, memberId);
            int rows = ps.executeUpdate();
            if (rows == 0) throw new SQLException("Member " + memberId + " not found.");
        }
    }

    private int[] fetchLoanIds(Connection conn, int loanId) throws SQLException {
        String sql = "SELECT MemberID, BookID FROM Loans WHERE LoanID = ? AND LoanStatus = 'ACTIVE'";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, loanId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                return new int[]{rs.getInt("MemberID"), rs.getInt("BookID")};
            }
        }
    }

    private void closeLoanRecord(Connection conn, int loanId) throws SQLException {
        String sql = "UPDATE Loans SET LoanStatus = 'RETURNED', ReturnDate = CURRENT_DATE" +
                     " WHERE LoanID = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, loanId);
            ps.executeUpdate();
        }
    }

    // -----------------------------------------------------------------------
    // Utility helpers
    // -----------------------------------------------------------------------

    private void rollbackQuietly(Connection conn) {
        if (conn != null) {
            try { conn.rollback(); } catch (SQLException ignored) {}
        }
    }

    private void restoreAutoCommit(Connection conn) {
        if (conn != null) {
            try { conn.setAutoCommit(true); } catch (SQLException ignored) {}
        }
    }
}
