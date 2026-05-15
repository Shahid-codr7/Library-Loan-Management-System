package com.library.connection;

import java.sql.*;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Phase 1 – Database Initialization & Schema Design
 *
 * Responsibilities:
 *  - Configure the embedded Apache Derby database
 *  - Create normalized tables: Members, Books, Loans
 *  - Define indexes on frequently queried columns
 *  - Populate baseline seed data
 *  - Manage connection lifecycle and graceful shutdown
 */
public class ConnectionManager {

    private static final Logger LOGGER = Logger.getLogger(ConnectionManager.class.getName());

    /* ------------------------------------------------------------------ */
    /*  Derby JDBC constants                                                */
    /* ------------------------------------------------------------------ */
    private static final String DRIVER_CLASS  = "org.apache.derby.jdbc.EmbeddedDriver";
    private static final String DB_NAME       = "library_loan_db";
    private static final String DB_URL_CREATE = "jdbc:derby:" + DB_NAME + ";create=true";
    private static final String DB_URL_SHUT   = "jdbc:derby:" + DB_NAME + ";shutdown=true";

    /* Singleton connection (one embedded Derby instance per JVM) */
    private static Connection sharedConnection;

    // -----------------------------------------------------------------------
    // Public API
    // -----------------------------------------------------------------------

    /**
     * Returns the shared Connection, initialising the database on first call.
     */
    public static synchronized Connection getConnection() throws SQLException {
        if (sharedConnection == null || sharedConnection.isClosed()) {
            loadDriver();
            sharedConnection = DriverManager.getConnection(DB_URL_CREATE);
            LOGGER.info("Embedded Derby connection established → " + DB_NAME);
            bootstrapSchema(sharedConnection);
        }
        return sharedConnection;
    }

    /**
     * Cleanly shuts down the embedded Derby engine and releases all file locks.
     * Must be called once on application exit.
     */
    public static synchronized void shutdown() {
        closeQuietly(sharedConnection);
        sharedConnection = null;
        try {
            DriverManager.getConnection(DB_URL_SHUT);
        } catch (SQLException e) {
            // Derby signals clean shutdown with SQLState "08006" — that is expected
            if ("08006".equals(e.getSQLState()) || "XJ015".equals(e.getSQLState())) {
                LOGGER.info("Derby engine shut down cleanly.");
            } else {
                LOGGER.log(Level.WARNING, "Unexpected shutdown error: " + e.getMessage(), e);
            }
        }
    }

    /**
     * Closes a Connection silently (null-safe).
     */
    public static void closeQuietly(Connection conn) {
        if (conn != null) {
            try { conn.close(); } catch (SQLException ignored) {}
        }
    }

    /**
     * Closes a Statement silently (null-safe).
     */
    public static void closeQuietly(Statement stmt) {
        if (stmt != null) {
            try { stmt.close(); } catch (SQLException ignored) {}
        }
    }

    /**
     * Closes a ResultSet silently (null-safe).
     */
    public static void closeQuietly(ResultSet rs) {
        if (rs != null) {
            try { rs.close(); } catch (SQLException ignored) {}
        }
    }

    // -----------------------------------------------------------------------
    // Private helpers
    // -----------------------------------------------------------------------

    /** Loads the Derby embedded driver class. */
    private static void loadDriver() {
        try {
            Class.forName(DRIVER_CLASS);
        } catch (ClassNotFoundException e) {
            throw new RuntimeException(
                    "Apache Derby driver not found. Ensure derby.jar is on the classpath.", e);
        }
    }

    /**
     * Creates schema and seeds data if the database is being created for the first time.
     * Uses DatabaseMetaData to avoid recreating existing tables (idempotent).
     */
    private static void bootstrapSchema(Connection conn) throws SQLException {
        if (tablesExist(conn)) {
            LOGGER.info("Schema already present — skipping DDL.");
            return;
        }
        LOGGER.info("Creating schema and seeding data...");
        createTables(conn);
        createIndexes(conn);
        seedData(conn);
        LOGGER.info("Schema initialisation complete.");
    }

    /** Returns true when the Members table is already present. */
    private static boolean tablesExist(Connection conn) throws SQLException {
        DatabaseMetaData meta = conn.getMetaData();
        try (ResultSet rs = meta.getTables(null, "APP", "MEMBERS", new String[]{"TABLE"})) {
            return rs.next();
        }
    }

    // -----------------------------------------------------------------------
    // DDL — Phase 1, Step 2
    // -----------------------------------------------------------------------

    private static void createTables(Connection conn) throws SQLException {
        String[] ddl = {
            // Members table
            "CREATE TABLE Members (" +
            "  MemberID       INT          NOT NULL GENERATED ALWAYS AS IDENTITY (START WITH 1, INCREMENT BY 1)," +
            "  Name           VARCHAR(100) NOT NULL," +
            "  Email          VARCHAR(150) NOT NULL," +
            "  Phone          VARCHAR(20)," +
            "  ActiveLoans    INT          NOT NULL DEFAULT 0," +
            "  RegisteredDate DATE         NOT NULL DEFAULT CURRENT_DATE," +
            "  CONSTRAINT pk_members     PRIMARY KEY (MemberID)," +
            "  CONSTRAINT uq_email       UNIQUE      (Email)," +
            "  CONSTRAINT ck_active_loans CHECK (ActiveLoans >= 0 AND ActiveLoans <= 5)" +
            ")",

            // Books table
            "CREATE TABLE Books (" +
            "  BookID         INT          NOT NULL GENERATED ALWAYS AS IDENTITY (START WITH 1, INCREMENT BY 1)," +
            "  ISBN           VARCHAR(20)  NOT NULL," +
            "  Title          VARCHAR(200) NOT NULL," +
            "  Author         VARCHAR(100) NOT NULL," +
            "  Genre          VARCHAR(50)," +
            "  Status         VARCHAR(15)  NOT NULL DEFAULT 'AVAILABLE'," +
            "  PublishedYear  INT," +
            "  CONSTRAINT pk_books   PRIMARY KEY (BookID)," +
            "  CONSTRAINT uq_isbn    UNIQUE      (ISBN)," +
            "  CONSTRAINT ck_status  CHECK (Status IN ('AVAILABLE','LOANED','MAINTENANCE'))" +
            ")",

            // Loans table
            "CREATE TABLE Loans (" +
            "  LoanID      INT  NOT NULL GENERATED ALWAYS AS IDENTITY (START WITH 1, INCREMENT BY 1)," +
            "  MemberID    INT  NOT NULL," +
            "  BookID      INT  NOT NULL," +
            "  LoanDate    DATE NOT NULL DEFAULT CURRENT_DATE," +
            "  DueDate     DATE NOT NULL," +
            "  ReturnDate  DATE," +
            "  LoanStatus  VARCHAR(10) NOT NULL DEFAULT 'ACTIVE'," +
            "  CONSTRAINT pk_loans        PRIMARY KEY (LoanID)," +
            "  CONSTRAINT fk_loans_member FOREIGN KEY (MemberID) REFERENCES Members(MemberID)," +
            "  CONSTRAINT fk_loans_book   FOREIGN KEY (BookID)   REFERENCES Books(BookID)," +
            "  CONSTRAINT ck_loan_status  CHECK (LoanStatus IN ('ACTIVE','RETURNED','OVERDUE'))," +
            "  CONSTRAINT ck_dates        CHECK (DueDate >= LoanDate)" +
            ")"
        };

        try (Statement stmt = conn.createStatement()) {
            for (String sql : ddl) {
                stmt.execute(sql);
                LOGGER.fine("DDL executed: " + sql.substring(0, Math.min(60, sql.length())));
            }
        }
    }

    // -----------------------------------------------------------------------
    // Indexes — Phase 1, Step 3
    // -----------------------------------------------------------------------

    private static void createIndexes(Connection conn) throws SQLException {
        String[] indexes = {
            "CREATE INDEX idx_books_isbn       ON Books(ISBN)",
            "CREATE INDEX idx_loans_memberid   ON Loans(MemberID)",
            "CREATE INDEX idx_loans_returndate ON Loans(ReturnDate)",
            "CREATE INDEX idx_loans_status     ON Loans(LoanStatus)",
            "CREATE INDEX idx_members_email    ON Members(Email)"
        };
        try (Statement stmt = conn.createStatement()) {
            for (String sql : indexes) {
                stmt.execute(sql);
                LOGGER.fine("Index created: " + sql);
            }
        }
        verifyIndexes(conn);
    }

    /** Uses DatabaseMetaData to programmatically confirm index creation. */
    private static void verifyIndexes(Connection conn) throws SQLException {
        DatabaseMetaData meta = conn.getMetaData();
        String[] tables = {"MEMBERS", "BOOKS", "LOANS"};
        for (String table : tables) {
            try (ResultSet rs = meta.getIndexInfo(null, "APP", table, false, false)) {
                while (rs.next()) {
                    String idxName = rs.getString("INDEX_NAME");
                    String col     = rs.getString("COLUMN_NAME");
                    if (idxName != null) {
                        LOGGER.fine(String.format("Verified index %s on %s(%s)", idxName, table, col));
                    }
                }
            }
        }
    }

    // -----------------------------------------------------------------------
    // Seed Data — Phase 1, Step 4
    // -----------------------------------------------------------------------

    private static void seedData(Connection conn) throws SQLException {
        conn.setAutoCommit(false);
        try {
            seedMembers(conn);
            seedBooks(conn);
            seedLoans(conn);
            conn.commit();
            LOGGER.info("Seed data committed successfully.");
        } catch (SQLException e) {
            conn.rollback();
            LOGGER.log(Level.SEVERE, "Seed data rollback triggered: " + e.getMessage(), e);
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    private static void seedMembers(Connection conn) throws SQLException {
        String sql = "INSERT INTO Members (Name, Email, Phone) VALUES (?, ?, ?)";
        Object[][] members = {
            {"Alice Johnson",  "alice@library.com",  "555-1001"},
            {"Bob Williams",   "bob@library.com",    "555-1002"},
            {"Carol Martinez", "carol@library.com",  "555-1003"},
            {"David Brown",    "david@library.com",  "555-1004"},
            {"Eva Davis",      "eva@library.com",    "555-1005"}
        };
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (Object[] m : members) {
                ps.setString(1, (String) m[0]);
                ps.setString(2, (String) m[1]);
                ps.setString(3, (String) m[2]);
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private static void seedBooks(Connection conn) throws SQLException {
        String sql = "INSERT INTO Books (ISBN, Title, Author, Genre, PublishedYear) VALUES (?, ?, ?, ?, ?)";
        Object[][] books = {
            {"978-0-06-112008-4", "To Kill a Mockingbird",    "Harper Lee",          "Fiction",  1960},
            {"978-0-7432-7356-5", "1984",                     "George Orwell",       "Dystopia", 1949},
            {"978-0-14-028329-7", "Of Mice and Men",          "John Steinbeck",      "Fiction",  1937},
            {"978-0-7432-7357-2", "Brave New World",          "Aldous Huxley",       "Dystopia", 1932},
            {"978-0-06-093546-9", "To Kill a Songbird",       "R.A. Salvatore",      "Fantasy",  2003},
            {"978-0-451-52493-5", "Fahrenheit 451",           "Ray Bradbury",        "Dystopia", 1953},
            {"978-0-7432-7000-7", "The Great Gatsby",         "F. Scott Fitzgerald", "Fiction",  1925},
            {"978-0-316-76948-0", "The Catcher in the Rye",  "J.D. Salinger",       "Fiction",  1951},
            {"978-0-06-112009-1", "Go Set a Watchman",        "Harper Lee",          "Fiction",  2015},
            {"978-0-14-028330-3", "East of Eden",             "John Steinbeck",      "Fiction",  1952}
        };
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (Object[] b : books) {
                ps.setString(1, (String) b[0]);
                ps.setString(2, (String) b[1]);
                ps.setString(3, (String) b[2]);
                ps.setString(4, (String) b[3]);
                ps.setInt   (5, (int)    b[4]);
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private static void seedLoans(Connection conn) throws SQLException {
        // Mark book 1 as LOANED
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE Books SET Status = 'LOANED' WHERE BookID = 1")) {
            ps.executeUpdate();
        }
        // Insert a corresponding active loan
        String sql =
            "INSERT INTO Loans (MemberID, BookID, LoanDate, DueDate, LoanStatus)" +
            " VALUES (1, 1, CURRENT_DATE, {fn TIMESTAMPADD(SQL_TSI_DAY, 14, CURRENT_TIMESTAMP)}, 'ACTIVE')";
        // Derby doesn't support TIMESTAMPADD in DATE context cleanly; use simple DATE arithmetic
        String sql2 =
            "INSERT INTO Loans (MemberID, BookID, DueDate, LoanStatus)" +
            " VALUES (1, 1, CURRENT_DATE + 14, 'ACTIVE')";
        try (Statement stmt = conn.createStatement()) {
            stmt.execute(sql2);
        }
        // Update member active loan count
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE Members SET ActiveLoans = ActiveLoans + 1 WHERE MemberID = 1")) {
            ps.executeUpdate();
        }
    }
}
