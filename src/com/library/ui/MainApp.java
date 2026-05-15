package com.library.ui;

import com.library.benchmark.PerformanceEvaluator;
import com.library.business.BusinessLogic;
import com.library.connection.ConnectionManager;
import com.library.model.Book;
import com.library.model.Loan;
import com.library.model.Member;
import com.library.transaction.TransactionService;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Scanner;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Phase 3 – Main CLI Interface & Workflow Orchestration
 * Provides a menu-driven console application exposing all
 * library loan management features and performance benchmarks.
 */
public class MainApp {

    private static final Logger LOGGER = Logger.getLogger(MainApp.class.getName());

    private final BusinessLogic        business    = new BusinessLogic();
    private final TransactionService   txService   = new TransactionService();
    private final PerformanceEvaluator evaluator   = new PerformanceEvaluator();
    private final Scanner              scanner     = new Scanner(System.in);

    // -----------------------------------------------------------------------
    // Entry point
    // -----------------------------------------------------------------------

    public static void main(String[] args) {
        configureLogging();

        System.out.println("╔═══════════════════════════════════════════════════╗");
        System.out.println("║    Library Loan Management System — JDBC/Derby    ║");
        System.out.println("╚═══════════════════════════════════════════════════╝");

        try {
            // Initialise database (Phase 1 — schema + seed)
            Connection conn = ConnectionManager.getConnection();
            System.out.println("[DB] Connected to embedded Derby database. ✓\n");

            new MainApp().run();

        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "Fatal database error: " + e.getMessage(), e);
        } finally {
            // Phase 5 – graceful shutdown
            System.out.println("\n[System] Shutting down Derby engine...");
            ConnectionManager.shutdown();
            System.out.println("[System] Goodbye.");
        }
    }

    // -----------------------------------------------------------------------
    // Main loop
    // -----------------------------------------------------------------------

    private void run() {
        boolean running = true;
        while (running) {
            printMainMenu();
            int choice = readInt("Select option: ");
            switch (choice) {
                case 1 -> memberMenu();
                case 2 -> bookMenu();
                case 3 -> loanMenu();
                case 4 -> queryMenu();
                case 5 -> benchmarkMenu();
                case 6 -> txService.demonstrateConstraintViolation();
                case 0 -> running = false;
                default -> System.out.println("  Invalid option. Please try again.");
            }
        }
    }

    // -----------------------------------------------------------------------
    // Sub-menus
    // -----------------------------------------------------------------------

    private void memberMenu() {
        System.out.println("\n── Member Management ──");
        System.out.println("  1. Register new member");
        System.out.println("  2. List all members");
        System.out.println("  3. View member by ID");
        System.out.println("  0. Back");
        int choice = readInt("Select: ");
        switch (choice) {
            case 1 -> registerMember();
            case 2 -> business.printMembers(business.getAllMembers());
            case 3 -> viewMember();
        }
    }

    private void bookMenu() {
        System.out.println("\n── Book Catalog ──");
        System.out.println("  1. Add new book");
        System.out.println("  2. List all books");
        System.out.println("  3. Find book by ISBN");
        System.out.println("  0. Back");
        int choice = readInt("Select: ");
        switch (choice) {
            case 1 -> addBook();
            case 2 -> business.printBooks(business.getAllBooks());
            case 3 -> findBookByIsbn();
        }
    }

    private void loanMenu() {
        System.out.println("\n── Loan Operations ──");
        System.out.println("  1. Process new loan");
        System.out.println("  2. Process book return");
        System.out.println("  3. List all loans");
        System.out.println("  0. Back");
        int choice = readInt("Select: ");
        switch (choice) {
            case 1 -> processLoan();
            case 2 -> processReturn();
            case 3 -> business.printLoans(business.getAllLoans());
        }
    }

    private void queryMenu() {
        System.out.println("\n── Query Centre ──");
        System.out.println("  1. Active loans by member ID");
        System.out.println("  2. Overdue loans");
        System.out.println("  0. Back");
        int choice = readInt("Select: ");
        switch (choice) {
            case 1 -> {
                int id = readInt("Enter MemberID: ");
                List<Loan> loans = business.getActiveLoansByMember(id);
                System.out.println("Active loans for Member " + id + ":");
                business.printLoans(loans);
            }
            case 2 -> {
                System.out.println("Overdue loans:");
                business.printLoans(business.getOverdueLoans());
            }
        }
    }

    private void benchmarkMenu() {
        System.out.println("\n── Performance Benchmarks ──");
        System.out.println("  This will run all 4 test suites (may take a few minutes).");
        System.out.print("  Proceed? (y/n): ");
        String ans = scanner.nextLine().trim();
        if ("y".equalsIgnoreCase(ans)) {
            evaluator.runAllBenchmarks();
        }
    }

    // -----------------------------------------------------------------------
    // Action handlers
    // -----------------------------------------------------------------------

    private void registerMember() {
        System.out.println("\n[Register Member]");
        String name  = readString("  Name  : ");
        String email = readString("  Email : ");
        String phone = readString("  Phone : ");
        int id = business.registerMember(name, email, phone);
        if (id > 0) System.out.println("  ✓ Member registered with ID = " + id);
        else         System.out.println("  ✗ Registration failed (check logs).");
    }

    private void viewMember() {
        int id = readInt("Enter MemberID: ");
        Member m = business.getMemberById(id);
        if (m != null) System.out.println("  " + m);
        else            System.out.println("  Member not found.");
    }

    private void addBook() {
        System.out.println("\n[Add Book]");
        String isbn   = readString("  ISBN          : ");
        String title  = readString("  Title         : ");
        String author = readString("  Author        : ");
        String genre  = readString("  Genre         : ");
        int    year   = readInt   ("  Published Year: ");
        int id = business.addBook(isbn, title, author, genre, year);
        if (id > 0) System.out.println("  ✓ Book added with ID = " + id);
        else         System.out.println("  ✗ Failed to add book (duplicate ISBN?).");
    }

    private void findBookByIsbn() {
        String isbn = readString("Enter ISBN: ");
        Book b = business.findBookByIsbn(isbn);
        if (b != null) System.out.println("  " + b);
        else            System.out.println("  Book not found.");
    }

    private void processLoan() {
        System.out.println("\n[Process Loan]");
        int bookId   = readInt("  Book ID  : ");
        int memberId = readInt("  Member ID: ");
        int loanId   = txService.processLoan(bookId, memberId);
        if (loanId > 0) System.out.println("  ✓ Loan created — LoanID = " + loanId);
        else             System.out.println("  ✗ Loan failed (book unavailable or member at limit).");
    }

    private void processReturn() {
        int loanId = readInt("Enter LoanID to return: ");
        boolean ok = txService.processReturn(loanId);
        System.out.println(ok
            ? "  ✓ Return processed successfully."
            : "  ✗ Return failed (loan not found or already returned).");
    }

    // -----------------------------------------------------------------------
    // Menu / UI helpers
    // -----------------------------------------------------------------------

    private void printMainMenu() {
        System.out.println("\n┌─────────────────────────────────────┐");
        System.out.println("│           MAIN MENU                 │");
        System.out.println("├─────────────────────────────────────┤");
        System.out.println("│  1. Member Management               │");
        System.out.println("│  2. Book Catalog                    │");
        System.out.println("│  3. Loan Operations                 │");
        System.out.println("│  4. Query Centre                    │");
        System.out.println("│  5. Performance Benchmarks          │");
        System.out.println("│  6. Demo: Constraint Violation/ACID │");
        System.out.println("│  0. Exit                            │");
        System.out.println("└─────────────────────────────────────┘");
    }

    private String readString(String prompt) {
        System.out.print(prompt);
        return scanner.nextLine().trim();
    }

    private int readInt(String prompt) {
        while (true) {
            System.out.print(prompt);
            try {
                return Integer.parseInt(scanner.nextLine().trim());
            } catch (NumberFormatException e) {
                System.out.println("  Please enter a valid number.");
            }
        }
    }

    /** Suppresses verbose Derby boilerplate logging at startup. */
    private static void configureLogging() {
        System.setProperty("derby.stream.error.field",
                "com.library.ui.MainApp.DEV_NULL");
        java.util.logging.LogManager.getLogManager().reset();
        Logger root = Logger.getLogger("");
        root.setLevel(Level.WARNING);
        // Re-enable our own package at INFO
        Logger.getLogger("com.library").setLevel(Level.INFO);
    }

    /** Derby log sink — discards engine-internal messages. */
    @SuppressWarnings("unused")
    public static final java.io.OutputStream DEV_NULL = new java.io.OutputStream() {
        @Override public void write(int b) {}
    };
}
