package com.library.business;

import com.library.connection.ConnectionManager;
import com.library.model.Book;
import com.library.model.Loan;
import com.library.model.Member;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Phase 3 – Core Application Workflow
 *
 * Responsibilities:
 *  - Register members and add books to the catalog
 *  - Query active loans by member and overdue books
 *  - All queries use PreparedStatement (parameterized)
 *  - Resource cleanup via try-with-resources throughout
 */
public class BusinessLogic {

    private static final Logger LOGGER = Logger.getLogger(BusinessLogic.class.getName());

    // -----------------------------------------------------------------------
    // Member Operations
    // -----------------------------------------------------------------------

    /**
     * Registers a new library member.
     *
     * @return the auto-generated MemberID, or -1 on failure
     */
    public int registerMember(String name, String email, String phone) {
        final String sql =
            "INSERT INTO Members (Name, Email, Phone) VALUES (?, ?, ?)";

        try (Connection conn = ConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setString(1, name);
            ps.setString(2, email);
            ps.setString(3, phone);
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    int id = keys.getInt(1);
                    LOGGER.info("Member registered: " + name + " → ID=" + id);
                    return id;
                }
            }
        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "registerMember failed: " + e.getMessage(), e);
        }
        return -1;
    }

    /**
     * Retrieves all members from the database.
     */
    public List<Member> getAllMembers() {
        final String sql =
            "SELECT MemberID, Name, Email, Phone, ActiveLoans, RegisteredDate" +
            " FROM Members ORDER BY MemberID";

        List<Member> members = new ArrayList<>();
        try (Connection conn = ConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                Member m = new Member();
                m.setMemberId(rs.getInt("MemberID"));
                m.setName    (rs.getString("Name"));
                m.setEmail   (rs.getString("Email"));
                m.setPhone   (rs.getString("Phone"));
                m.setActiveLoans(rs.getInt("ActiveLoans"));
                Date d = rs.getDate("RegisteredDate");
                if (d != null) m.setRegisteredDate(d.toLocalDate());
                members.add(m);
            }
        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "getAllMembers failed: " + e.getMessage(), e);
        }
        return members;
    }

    /**
     * Looks up a member by their primary key.
     */
    public Member getMemberById(int memberId) {
        final String sql =
            "SELECT MemberID, Name, Email, Phone, ActiveLoans, RegisteredDate" +
            " FROM Members WHERE MemberID = ?";

        try (Connection conn = ConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, memberId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    Member m = new Member();
                    m.setMemberId(rs.getInt("MemberID"));
                    m.setName    (rs.getString("Name"));
                    m.setEmail   (rs.getString("Email"));
                    m.setPhone   (rs.getString("Phone"));
                    m.setActiveLoans(rs.getInt("ActiveLoans"));
                    Date d = rs.getDate("RegisteredDate");
                    if (d != null) m.setRegisteredDate(d.toLocalDate());
                    return m;
                }
            }
        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "getMemberById failed: " + e.getMessage(), e);
        }
        return null;
    }

    // -----------------------------------------------------------------------
    // Book / Catalog Operations
    // -----------------------------------------------------------------------

    /**
     * Adds a new book to the library catalog.
     *
     * @return generated BookID, or -1 on failure
     */
    public int addBook(String isbn, String title, String author, String genre, int year) {
        final String sql =
            "INSERT INTO Books (ISBN, Title, Author, Genre, PublishedYear) VALUES (?, ?, ?, ?, ?)";

        try (Connection conn = ConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setString(1, isbn);
            ps.setString(2, title);
            ps.setString(3, author);
            ps.setString(4, genre);
            ps.setInt   (5, year);
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    int id = keys.getInt(1);
                    LOGGER.info("Book added: '" + title + "' → ID=" + id);
                    return id;
                }
            }
        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "addBook failed: " + e.getMessage(), e);
        }
        return -1;
    }

    /**
     * Retrieves all books, ordered by title.
     */
    public List<Book> getAllBooks() {
        final String sql =
            "SELECT BookID, ISBN, Title, Author, Genre, Status, PublishedYear" +
            " FROM Books ORDER BY Title";

        List<Book> books = new ArrayList<>();
        try (Connection conn = ConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                books.add(mapBook(rs));
            }
        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "getAllBooks failed: " + e.getMessage(), e);
        }
        return books;
    }

    /**
     * Finds a book by ISBN using the indexed column (Phase 1 index: idx_books_isbn).
     */
    public Book findBookByIsbn(String isbn) {
        final String sql =
            "SELECT BookID, ISBN, Title, Author, Genre, Status, PublishedYear" +
            " FROM Books WHERE ISBN = ?";

        try (Connection conn = ConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, isbn);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return mapBook(rs);
            }
        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "findBookByIsbn failed: " + e.getMessage(), e);
        }
        return null;
    }

    // -----------------------------------------------------------------------
    // Loan Query Operations
    // -----------------------------------------------------------------------

    /**
     * Retrieves all active loans for a specific member (uses idx_loans_memberid).
     */
    public List<Loan> getActiveLoansByMember(int memberId) {
        final String sql =
            "SELECT l.LoanID, l.MemberID, l.BookID, l.LoanDate, l.DueDate, l.ReturnDate," +
            "       l.LoanStatus, m.Name AS MemberName, b.Title AS BookTitle" +
            " FROM Loans l" +
            " JOIN Members m ON l.MemberID = m.MemberID" +
            " JOIN Books   b ON l.BookID   = b.BookID" +
            " WHERE l.MemberID = ? AND l.LoanStatus = 'ACTIVE'" +
            " ORDER BY l.DueDate";

        List<Loan> loans = new ArrayList<>();
        try (Connection conn = ConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, memberId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) loans.add(mapLoan(rs));
            }
        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "getActiveLoansByMember failed: " + e.getMessage(), e);
        }
        return loans;
    }

    /**
     * Retrieves all overdue loans (ReturnDate IS NULL AND DueDate < TODAY).
     * Uses idx_loans_returndate and idx_loans_status indexes.
     */
    public List<Loan> getOverdueLoans() {
        final String sql =
            "SELECT l.LoanID, l.MemberID, l.BookID, l.LoanDate, l.DueDate, l.ReturnDate," +
            "       l.LoanStatus, m.Name AS MemberName, b.Title AS BookTitle" +
            " FROM Loans l" +
            " JOIN Members m ON l.MemberID = m.MemberID" +
            " JOIN Books   b ON l.BookID   = b.BookID" +
            " WHERE l.LoanStatus = 'ACTIVE' AND l.DueDate < CURRENT_DATE" +
            " ORDER BY l.DueDate";

        List<Loan> loans = new ArrayList<>();
        try (Connection conn = ConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) loans.add(mapLoan(rs));

        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "getOverdueLoans failed: " + e.getMessage(), e);
        }
        return loans;
    }

    /**
     * Retrieves all loans regardless of status (admin view).
     */
    public List<Loan> getAllLoans() {
        final String sql =
            "SELECT l.LoanID, l.MemberID, l.BookID, l.LoanDate, l.DueDate, l.ReturnDate," +
            "       l.LoanStatus, m.Name AS MemberName, b.Title AS BookTitle" +
            " FROM Loans l" +
            " JOIN Members m ON l.MemberID = m.MemberID" +
            " JOIN Books   b ON l.BookID   = b.BookID" +
            " ORDER BY l.LoanDate DESC";

        List<Loan> loans = new ArrayList<>();
        try (Connection conn = ConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) loans.add(mapLoan(rs));

        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "getAllLoans failed: " + e.getMessage(), e);
        }
        return loans;
    }

    // -----------------------------------------------------------------------
    // Display Helpers
    // -----------------------------------------------------------------------

    public void printMembers(List<Member> members) {
        if (members.isEmpty()) { System.out.println("  (no records)"); return; }
        System.out.printf("%-6s %-22s %-25s %-12s %s%n",
                "ID", "Name", "Email", "Phone", "ActiveLoans");
        System.out.println("-".repeat(80));
        for (Member m : members) {
            System.out.printf("%-6d %-22s %-25s %-12s %d%n",
                    m.getMemberId(), m.getName(), m.getEmail(),
                    m.getPhone() != null ? m.getPhone() : "-", m.getActiveLoans());
        }
    }

    public void printBooks(List<Book> books) {
        if (books.isEmpty()) { System.out.println("  (no records)"); return; }
        System.out.printf("%-6s %-22s %-26s %-14s %s%n",
                "ID", "ISBN", "Title", "Author", "Status");
        System.out.println("-".repeat(85));
        for (Book b : books) {
            System.out.printf("%-6d %-22s %-26s %-14s %s%n",
                    b.getBookId(), b.getIsbn(),
                    truncate(b.getTitle(), 24), truncate(b.getAuthor(), 14), b.getStatus());
        }
    }

    public void printLoans(List<Loan> loans) {
        if (loans.isEmpty()) { System.out.println("  (no records)"); return; }
        System.out.printf("%-8s %-18s %-24s %-12s %s%n",
                "LoanID", "Member", "Book", "DueDate", "Status");
        System.out.println("-".repeat(80));
        for (Loan l : loans) {
            System.out.printf("%-8d %-18s %-24s %-12s %s%n",
                    l.getLoanId(),
                    truncate(l.getMemberName(), 16),
                    truncate(l.getBookTitle(), 22),
                    l.getDueDate(), l.getLoanStatus());
        }
    }

    // -----------------------------------------------------------------------
    // Private mapping helpers
    // -----------------------------------------------------------------------

    private Book mapBook(ResultSet rs) throws SQLException {
        Book b = new Book();
        b.setBookId      (rs.getInt   ("BookID"));
        b.setIsbn        (rs.getString("ISBN"));
        b.setTitle       (rs.getString("Title"));
        b.setAuthor      (rs.getString("Author"));
        b.setGenre       (rs.getString("Genre"));
        b.setPublishedYear(rs.getInt  ("PublishedYear"));
        String status = rs.getString("Status");
        if (status != null) b.setStatus(Book.Status.valueOf(status));
        return b;
    }

    private Loan mapLoan(ResultSet rs) throws SQLException {
        Loan l = new Loan();
        l.setLoanId   (rs.getInt   ("LoanID"));
        l.setMemberId (rs.getInt   ("MemberID"));
        l.setBookId   (rs.getInt   ("BookID"));
        Date ld = rs.getDate("LoanDate"); if (ld != null) l.setLoanDate(ld.toLocalDate());
        Date dd = rs.getDate("DueDate");  if (dd != null) l.setDueDate(dd.toLocalDate());
        Date rd = rs.getDate("ReturnDate"); if (rd != null) l.setReturnDate(rd.toLocalDate());
        String st = rs.getString("LoanStatus");
        if (st != null) l.setLoanStatus(Loan.LoanStatus.valueOf(st));
        l.setMemberName(rs.getString("MemberName"));
        l.setBookTitle (rs.getString("BookTitle"));
        return l;
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
