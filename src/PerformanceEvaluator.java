package com.library.benchmark;

import com.library.connection.ConnectionManager;

import java.io.FileWriter;
import java.io.IOException;
import java.sql.*;
import java.util.*;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Phase 4 – Performance Evaluation Framework
 *
 * Test suites (3 runs each, averaged):
 *  1. Insert Strategy  : individual executeUpdate() vs addBatch()/executeBatch()
 *  2. Query Strategy   : full-table scan vs indexed lookup on Loans table
 *  3. Statement Type   : raw Statement (string concat) vs PreparedStatement
 *  4. Transaction Gran.: per-operation commit vs batched commit (100 ops)
 *
 * Timing via System.nanoTime() → converted to milliseconds.
 * Outputs console table + benchmark_report.csv.
 */
public class PerformanceEvaluator {

    private static final Logger LOGGER = Logger.getLogger(PerformanceEvaluator.class.getName());

    private static final int RUNS        = 3;
    private static final int SMALL_BATCH = 1_000;
    private static final int LARGE_BATCH = 10_000;
    private static final int TX_OPS      = 100;

    /** Collects all benchmark results for final report. */
    private final List<BenchmarkResult> results = new ArrayList<>();

    // -----------------------------------------------------------------------
    // Entry point
    // -----------------------------------------------------------------------

    /**
     * Runs all benchmark suites, prints a console table, and writes a CSV report.
     */
    public void runAllBenchmarks() {
        System.out.println("\n" + "=".repeat(75));
        System.out.println("  PERFORMANCE EVALUATION — Library Loan Management System");
        System.out.println("=".repeat(75));

        try {
            warmUp();                          // Phase 4, Step 3 – JVM/Derby warm-up

            suite1_InsertStrategy(SMALL_BATCH);
            suite1_InsertStrategy(LARGE_BATCH);
            suite2_QueryStrategy();
            suite3_StatementType();
            suite4_TransactionGranularity();

            printConsoleTable();
            writeCsvReport("benchmark_report.csv");

        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "Benchmark error: " + e.getMessage(), e);
        } finally {
            cleanupBenchmarkData();
        }
    }

    // -----------------------------------------------------------------------
    // Warm-up — Phase 4, Step 3
    // -----------------------------------------------------------------------

    private void warmUp() throws SQLException {
        System.out.println("\n[Warm-up] Stabilising JVM JIT and Derby buffer cache (100ms)...");
        long end = System.currentTimeMillis() + 100;
        try (Connection conn = ConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT COUNT(*) FROM Loans")) {
            while (System.currentTimeMillis() < end) {
                try (ResultSet rs = ps.executeQuery()) { rs.next(); }
            }
        }
        System.gc();   // optional GC before timing (as per spec)
        System.out.println("[Warm-up] Complete.\n");
    }

    // -----------------------------------------------------------------------
    // Suite 1: Insert Strategy
    // -----------------------------------------------------------------------

    private void suite1_InsertStrategy(int recordCount) throws SQLException {
        // --- Individual inserts ---
        long[] individualTimes = new long[RUNS];
        for (int run = 0; run < RUNS; run++) {
            cleanBenchmarkMembers(recordCount);
            long start = System.nanoTime();
            insertIndividual(recordCount);
            individualTimes[run] = System.nanoTime() - start;
        }
        BenchmarkResult r1 = new BenchmarkResult(
            "Insert – Individual executeUpdate()",
            recordCount + " records",
            individualTimes
        );
        results.add(r1);
        System.out.println("[Suite 1] Individual inserts (" + recordCount + "): " + r1.summary());

        // --- Batch inserts ---
        long[] batchTimes = new long[RUNS];
        for (int run = 0; run < RUNS; run++) {
            cleanBenchmarkMembers(recordCount);
            long start = System.nanoTime();
            insertBatch(recordCount);
            batchTimes[run] = System.nanoTime() - start;
        }
        BenchmarkResult r2 = new BenchmarkResult(
            "Insert – Batch executeBatch()",
            recordCount + " records",
            batchTimes
        );
        results.add(r2);
        System.out.println("[Suite 1] Batch inserts     (" + recordCount + "): " + r2.summary());
    }

    private void insertIndividual(int count) throws SQLException {
        String sql = "INSERT INTO Members (Name, Email, Phone) VALUES (?, ?, ?)";
        try (Connection conn = ConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            conn.setAutoCommit(false);
            for (int i = 0; i < count; i++) {
                ps.setString(1, "BenchUser_" + i);
                ps.setString(2, "bench_" + i + "_" + System.nanoTime() + "@test.com");
                ps.setString(3, "000-0000");
                ps.executeUpdate();
            }
            conn.commit();
            conn.setAutoCommit(true);
        }
    }

    private void insertBatch(int count) throws SQLException {
        String sql = "INSERT INTO Members (Name, Email, Phone) VALUES (?, ?, ?)";
        try (Connection conn = ConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            conn.setAutoCommit(false);
            for (int i = 0; i < count; i++) {
                ps.setString(1, "BenchUser_" + i);
                ps.setString(2, "batch_" + i + "_" + System.nanoTime() + "@test.com");
                ps.setString(3, "000-0000");
                ps.addBatch();
                if ((i + 1) % 500 == 0) ps.executeBatch(); // flush every 500
            }
            ps.executeBatch();
            conn.commit();
            conn.setAutoCommit(true);
        }
    }

    // -----------------------------------------------------------------------
    // Suite 2: Query Strategy – full scan vs indexed lookup
    // -----------------------------------------------------------------------

    private void suite2_QueryStrategy() throws SQLException {
        // Full-table scan (no WHERE index hint, Derby optimiser may still use index)
        long[] scanTimes = new long[RUNS];
        for (int run = 0; run < RUNS; run++) {
            long start = System.nanoTime();
            fullTableScanLoans();
            scanTimes[run] = System.nanoTime() - start;
        }
        BenchmarkResult r3 = new BenchmarkResult(
            "Query – Full-table scan (Loans)",
            "All rows",
            scanTimes
        );
        results.add(r3);
        System.out.println("[Suite 2] Full-table scan: " + r3.summary());

        // Indexed lookup on MemberID (idx_loans_memberid)
        long[] indexedTimes = new long[RUNS];
        for (int run = 0; run < RUNS; run++) {
            long start = System.nanoTime();
            indexedLookupLoans(1);
            indexedTimes[run] = System.nanoTime() - start;
        }
        BenchmarkResult r4 = new BenchmarkResult(
            "Query – Indexed lookup  (Loans.MemberID)",
            "MemberID = 1",
            indexedTimes
        );
        results.add(r4);
        System.out.println("[Suite 2] Indexed lookup:  " + r4.summary());
    }

    private void fullTableScanLoans() throws SQLException {
        String sql = "SELECT * FROM Loans";
        try (Connection conn = ConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) { rs.getInt("LoanID"); }
        }
    }

    private void indexedLookupLoans(int memberId) throws SQLException {
        String sql = "SELECT * FROM Loans WHERE MemberID = ?";
        try (Connection conn = ConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, memberId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) { rs.getInt("LoanID"); }
            }
        }
    }

    // -----------------------------------------------------------------------
    // Suite 3: Statement vs PreparedStatement
    // -----------------------------------------------------------------------

    private void suite3_StatementType() throws SQLException {
        final int queries = 200;

        // Raw Statement (string concatenation — anti-pattern, measured for comparison)
        long[] rawTimes = new long[RUNS];
        for (int run = 0; run < RUNS; run++) {
            long start = System.nanoTime();
            rawStatementQueries(queries);
            rawTimes[run] = System.nanoTime() - start;
        }
        BenchmarkResult r5 = new BenchmarkResult(
            "Statement – Raw string concat",
            queries + " queries",
            rawTimes
        );
        results.add(r5);
        System.out.println("[Suite 3] Raw Statement:     " + r5.summary());

        // PreparedStatement (pre-compiled, cache-friendly)
        long[] prepTimes = new long[RUNS];
        for (int run = 0; run < RUNS; run++) {
            long start = System.nanoTime();
            preparedStatementQueries(queries);
            prepTimes[run] = System.nanoTime() - start;
        }
        BenchmarkResult r6 = new BenchmarkResult(
            "Statement – PreparedStatement",
            queries + " queries",
            prepTimes
        );
        results.add(r6);
        System.out.println("[Suite 3] PreparedStatement: " + r6.summary());
    }

    @SuppressWarnings("SqlSourceToSinkFlow")
    private void rawStatementQueries(int count) throws SQLException {
        try (Connection conn = ConnectionManager.getConnection();
             Statement stmt = conn.createStatement()) {
            for (int i = 1; i <= count; i++) {
                // Intentional string concatenation to simulate anti-pattern
                String sql = "SELECT * FROM Members WHERE MemberID = " + (i % 5 + 1);
                try (ResultSet rs = stmt.executeQuery(sql)) { rs.next(); }
            }
        }
    }

    private void preparedStatementQueries(int count) throws SQLException {
        String sql = "SELECT * FROM Members WHERE MemberID = ?";
        try (Connection conn = ConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 1; i <= count; i++) {
                ps.setInt(1, i % 5 + 1);
                try (ResultSet rs = ps.executeQuery()) { rs.next(); }
            }
        }
    }

    // -----------------------------------------------------------------------
    // Suite 4: Transaction Granularity
    // -----------------------------------------------------------------------

    private void suite4_TransactionGranularity() throws SQLException {
        // Per-operation commit
        long[] perOpTimes = new long[RUNS];
        for (int run = 0; run < RUNS; run++) {
            cleanBenchmarkMembers(TX_OPS);
            long start = System.nanoTime();
            perOperationCommit(TX_OPS);
            perOpTimes[run] = System.nanoTime() - start;
        }
        BenchmarkResult r7 = new BenchmarkResult(
            "Transaction – Per-operation commit",
            TX_OPS + " operations",
            perOpTimes
        );
        results.add(r7);
        System.out.println("[Suite 4] Per-op commit:    " + r7.summary());

        // Batched commit
        long[] batchedTimes = new long[RUNS];
        for (int run = 0; run < RUNS; run++) {
            cleanBenchmarkMembers(TX_OPS);
            long start = System.nanoTime();
            batchedCommit(TX_OPS);
            batchedTimes[run] = System.nanoTime() - start;
        }
        BenchmarkResult r8 = new BenchmarkResult(
            "Transaction – Batched commit (all 100)",
            TX_OPS + " operations",
            batchedTimes
        );
        results.add(r8);
        System.out.println("[Suite 4] Batched commit:   " + r8.summary());
    }

    private void perOperationCommit(int count) throws SQLException {
        String sql = "INSERT INTO Members (Name, Email, Phone) VALUES (?, ?, ?)";
        try (Connection conn = ConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < count; i++) {
                conn.setAutoCommit(false);
                ps.setString(1, "TxUser_" + i);
                ps.setString(2, "tx_" + i + "_" + System.nanoTime() + "@test.com");
                ps.setString(3, "111-1111");
                ps.executeUpdate();
                conn.commit();
            }
            conn.setAutoCommit(true);
        }
    }

    private void batchedCommit(int count) throws SQLException {
        String sql = "INSERT INTO Members (Name, Email, Phone) VALUES (?, ?, ?)";
        try (Connection conn = ConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            conn.setAutoCommit(false);
            for (int i = 0; i < count; i++) {
                ps.setString(1, "TxUser_" + i);
                ps.setString(2, "txbatch_" + i + "_" + System.nanoTime() + "@test.com");
                ps.setString(3, "111-1111");
                ps.addBatch();
            }
            ps.executeBatch();
            conn.commit();
            conn.setAutoCommit(true);
        }
    }

    // -----------------------------------------------------------------------
    // Report generation — Phase 4, Step 4
    // -----------------------------------------------------------------------

    /** Prints a formatted table to stdout. */
    private void printConsoleTable() {
        System.out.println("\n" + "=".repeat(100));
        System.out.printf("%-46s %-20s %10s %14s%n",
                "Operation", "Complexity", "Avg (ms)", "Throughput(ops/s)");
        System.out.println("-".repeat(100));
        for (BenchmarkResult r : results) {
            System.out.printf("%-46s %-20s %10.2f %14.1f%n",
                    r.operation, r.complexity, r.avgMs(), r.throughput());
        }
        System.out.println("=".repeat(100));
        System.out.println("  Note: times averaged over " + RUNS + " runs. Lower = better.");
        System.out.println("=".repeat(100));
    }

    /** Writes results to a CSV file. */
    private void writeCsvReport(String filename) {
        try (FileWriter fw = new FileWriter(filename)) {
            fw.write("Operation,Complexity,Avg_ms,Stddev_ms,Throughput_ops_per_sec,Observation\n");
            for (BenchmarkResult r : results) {
                fw.write(String.format("\"%s\",\"%s\",%.2f,%.2f,%.1f,\"%s\"%n",
                        r.operation, r.complexity,
                        r.avgMs(), r.stdDevMs(), r.throughput(),
                        r.observation()));
            }
            System.out.println("\n[Report] CSV written to → " + filename);
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "Could not write CSV: " + e.getMessage(), e);
        }
    }

    // -----------------------------------------------------------------------
    // Cleanup helpers
    // -----------------------------------------------------------------------

    private void cleanBenchmarkMembers(int approxCount) {
        try (Connection conn = ConnectionManager.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("DELETE FROM Members WHERE Email LIKE '%@test.com'");
        } catch (SQLException ignored) {}
    }

    private void cleanupBenchmarkData() {
        try (Connection conn = ConnectionManager.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("DELETE FROM Members WHERE Name LIKE 'BenchUser_%' OR Name LIKE 'TxUser_%'");
            LOGGER.info("Benchmark data cleaned up.");
        } catch (SQLException ignored) {}
    }

    // -----------------------------------------------------------------------
    // Inner class: BenchmarkResult
    // -----------------------------------------------------------------------

    private static class BenchmarkResult {
        final String   operation;
        final String   complexity;
        final long[]   nanoTimes;

        BenchmarkResult(String operation, String complexity, long[] nanoTimes) {
            this.operation  = operation;
            this.complexity = complexity;
            this.nanoTimes  = Arrays.copyOf(nanoTimes, nanoTimes.length);
        }

        double avgMs() {
            long sum = 0;
            for (long t : nanoTimes) sum += t;
            return (sum / (double) nanoTimes.length) / 1_000_000.0;
        }

        double stdDevMs() {
            double avg = avgMs();
            double variance = 0;
            for (long t : nanoTimes) {
                double ms = t / 1_000_000.0;
                variance += (ms - avg) * (ms - avg);
            }
            return Math.sqrt(variance / nanoTimes.length);
        }

        double throughput() {
            // Derive record count from complexity string
            try {
                String numeric = complexity.replaceAll("[^0-9]", "");
                if (numeric.isEmpty()) return 0;
                int count = Integer.parseInt(numeric);
                return count / (avgMs() / 1000.0);
            } catch (NumberFormatException e) {
                return 0;
            }
        }

        String observation() {
            if (operation.contains("Batch"))          return "Batch reduces round-trips significantly";
            if (operation.contains("Indexed"))        return "Index eliminates full-scan overhead";
            if (operation.contains("PreparedStatement")) return "Parse once, execute many times";
            if (operation.contains("Per-operation"))  return "Each commit flushes WAL — high overhead";
            if (operation.contains("Batched commit")) return "Single WAL flush amortises cost";
            return "See analysis.md for details";
        }

        String summary() {
            return String.format("avg=%.2f ms, stddev=%.2f ms, throughput=%.0f ops/s",
                    avgMs(), stdDevMs(), throughput());
        }
    }
}
