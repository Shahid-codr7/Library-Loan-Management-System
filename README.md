# Library Loan Management System
### End-to-End JDBC Application with Transaction Management & Performance Evaluation
**Runtime**: Java 17+ | **Database**: Apache Derby (Embedded) | **Build**: Manual / javac

---
## Objective

The goal of this mini project is to build a complete JDBC-based database application using Apache Derby that demonstrates:

- Explicit transaction management
- Proper database design
- ACID property handling
- Error recovery using rollback/savepoints
- JDBC performance benchmarking
- Clean layered architecture

The system also compares different JDBC execution strategies and generates a structured performance report.

---

## Problem Statement

Develop a console-based **Library Loan Management System** where users can:

- Register library members
- Add/manage books
- Issue and return books
- Track active loans
- Benchmark JDBC database operations

The application must simulate real-world database operations while ensuring:

- Data consistency
- Transaction safety
- Proper rollback handling
- Efficient JDBC usage
- Performance measurement

---

## Core Idea of the Project

This project is not just a CRUD application.

It mainly focuses on the following concepts:

| Area | Purpose |
|---|---|
| JDBC Connectivity | Connecting Java with Derby DB |
| Transaction Management | Commit, rollback, savepoints |
| ACID Properties | Data integrity during failures |
| Prepared Statements | Secure and optimized queries |
| Benchmarking | Measuring JDBC performance |
| Database Optimization | Indexing and query efficiency |

---
## Project Structure

```
LibraryLoanSystem/
├── src/main/java/com/library/
│   ├── model/
│   │   ├── Member.java          # Member entity
│   │   ├── Book.java            # Book entity (with Status enum)
│   │   └── Loan.java            # Loan entity (with LoanStatus enum)
│   ├── connection/
│   │   └── ConnectionManager.java   # Phase 1 – Schema, indexes, seed data
│   ├── transaction/
│   │   └── TransactionService.java  # Phase 2 – Transactions, savepoints, ACID
│   ├── business/
│   │   └── BusinessLogic.java       # Phase 3 – CRUD, queries, PreparedStatements
│   ├── benchmark/
│   │   └── PerformanceEvaluator.java # Phase 4 – 4 benchmark suites + CSV report
│   └── ui/
│       └── MainApp.java             # Phase 3 – CLI, orchestration, shutdown
├── lib/
│   └── derby.jar                    # Apache Derby embedded driver (add manually)
├── README.md
└── analysis.md
```

---

## Dependencies

| Artifact | Version | Source |
|---|---|---|
| Apache Derby | 10.16.1.1 | https://db.apache.org/derby/derby_downloads.html |
| Java SE | 17+ | https://adoptium.net |

Download `derby.jar` from the Apache Derby release page and place it in `lib/`.

---

## Build Instructions

### 1 – Compile

```bash
# From project root
find src -name "*.java" > sources.txt

javac -cp lib/derby.jar -d out @sources.txt
```

### 2 – Run

```bash
java -cp "out:lib/derby.jar" com.library.ui.MainApp
```

> **Windows** — replace `:` with `;` in the classpath:
> ```
> java -cp "out;lib\derby.jar" com.library.ui.MainApp
> ```

The embedded Derby database (`library_loan_db/`) is created automatically in the working directory on first launch.

---

## Sample CLI Session

```
╔═══════════════════════════════════════════════════╗
║    Library Loan Management System — JDBC/Derby    ║
╚═══════════════════════════════════════════════════╝
[DB] Connected to embedded Derby database. ✓

┌─────────────────────────────────────┐
│           MAIN MENU                 │
├─────────────────────────────────────┤
│  1. Member Management               │
│  2. Book Catalog                    │
│  3. Loan Operations                 │
│  4. Query Centre                    │
│  5. Performance Benchmarks          │
│  6. Demo: Constraint Violation/ACID │
│  0. Exit                            │
└─────────────────────────────────────┘
Select option: 3

── Loan Operations ──
  1. Process new loan
  2. Process book return
  3. List all loans
Select: 1

[Process Loan]
  Book ID  : 2
  Member ID: 2
  ✓ Loan created — LoanID = 2

Select option: 5
  This will run all 4 test suites (may take a few minutes).
  Proceed? (y/n): y

[Warm-up] Stabilising JVM JIT and Derby buffer cache (100ms)...
[Warm-up] Complete.

[Suite 1] Individual inserts (1000):  avg=312.45 ms, stddev=8.21 ms, throughput=3200 ops/s
[Suite 1] Batch inserts     (1000):   avg=45.12  ms, stddev=2.10 ms, throughput=22162 ops/s
...
====================================================================================================
Operation                                      Complexity           Avg (ms)  Throughput(ops/s)
----------------------------------------------------------------------------------------------------
Insert – Individual executeUpdate()            1000 records           312.45            3201.0
Insert – Batch executeBatch()                  1000 records            45.12           22162.0
...
====================================================================================================
[Report] CSV written to → benchmark_report.csv
```

---

## Database Schema

```sql
Members (MemberID PK, Name, Email UNIQUE, Phone, ActiveLoans, RegisteredDate)
Books   (BookID PK,   ISBN UNIQUE, Title, Author, Genre, Status, PublishedYear)
Loans   (LoanID PK,   MemberID FK, BookID FK, LoanDate, DueDate, ReturnDate, LoanStatus)
```

### Indexes created
| Index | Table | Column |
|---|---|---|
| idx_books_isbn | Books | ISBN |
| idx_loans_memberid | Loans | MemberID |
| idx_loans_returndate | Loans | ReturnDate |
| idx_loans_status | Loans | LoanStatus |
| idx_members_email | Members | Email |

---

## Derby-Specific Notes

- **Embedded URL**: `jdbc:derby:library_loan_db;create=true`
- **Shutdown URL**: `jdbc:derby:library_loan_db;shutdown=true` (called on exit)
- SQLState `08006` on shutdown is expected and not an error
- Enable runtime statistics in Derby console:
  ```sql
  CALL SYSCS_UTIL.SYSCS_SET_RUNTIMESTATISTICS(1);
  ```
- Derby log written to `derby.log` in the working directory

---

## Performance Output Files

| File | Description |
|---|---|
| `benchmark_report.csv` | Machine-readable results (operation, avg_ms, stddev, throughput) |
| `derby.log` | Derby engine log (scan types, optimizer decisions) |
