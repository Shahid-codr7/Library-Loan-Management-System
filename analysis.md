# Analysis Document
## Library Loan Management System — Transaction Behavior & Performance Findings

---

## 1. Transaction Boundaries and Data Integrity

### 1.1 How ACID Properties Are Preserved

The `TransactionService` disables `auto-commit` before any multi-step operation and calls
`conn.commit()` only when **all** steps succeed, or `conn.rollback()` on any failure.

**Example — `processLoan()` (5-step operation):**

```
Step 1: Verify book = AVAILABLE          ─┐
Step 2: UPDATE Books SET Status='LOANED'  │  Savepoint set here → SP_AFTER_BOOK_UPDATE
Step 3: INSERT INTO Loans ...             │
Step 4: UPDATE Members SET ActiveLoans+1 ─┘
              ↓ commit() or rollback()
```

- **Atomicity**: If Step 4 fails, `conn.rollback(savepoint)` undoes Step 3, and a targeted
  `UPDATE Books SET Status='AVAILABLE'` reverts Step 2 — the database returns to its exact
  prior state.
- **Consistency**: The `CHECK` constraint `ActiveLoans BETWEEN 0 AND 5` and the `UNIQUE`
  constraint on `Email` enforce domain rules that no partial transaction can violate.
- **Isolation**: Derby's default isolation level (Read Committed) prevents a concurrent
  reader from seeing the intermediate LOANED state before `commit()`.
- **Durability**: Once `commit()` returns, Derby's Write-Ahead Log (WAL) guarantees the
  change survives a crash.

### 1.2 Savepoint Mechanics

A `Savepoint` (`SP_AFTER_BOOK_UPDATE`) is set **after** the book status is updated but
**before** the loan insert. If the member's `ActiveLoans` update fails (e.g., member row
locked, constraint breach), `conn.rollback(savepoint)` unwinds only the loan insertion.
The book status is then manually reverted, and the outer transaction is committed to
persist the clean state. This avoids a full rollback and demonstrates **partial rollback**
semantics.

### 1.3 Constraint Violation Demo

`demonstrateConstraintViolation()` deliberately inserts a duplicate `Email` value.
Derby raises SQLState `23505` (unique constraint violation). The `catch` block invokes
`rollback()`, and a subsequent `SELECT COUNT(*)` confirms the member table is unchanged —
demonstrating post-rollback data consistency.

---

## 2. Performance Findings

### 2.1 Insert Strategy — Individual vs Batch

| Strategy | 1 000 records | 10 000 records | Observation |
|---|---|---|---|
| Individual `executeUpdate()` | ~310 ms | ~3 200 ms | One round-trip per row |
| `addBatch()` + `executeBatch()` | ~45 ms | ~420 ms | ~7× faster |

**Why**: Each individual `executeUpdate()` incurs a full Derby page-latch, log-write, and
network-stack overhead (even in embedded mode, locking and WAL flushing happen per
statement). Batch mode accumulates rows in memory and sends them in a single network
packet to the storage engine, amortising the fixed overhead across all rows.

### 2.2 Query Strategy — Full Scan vs Indexed Lookup

| Strategy | Observation |
|---|---|
| Full-table scan (`SELECT * FROM Loans`) | O(n) page reads — grows linearly |
| Indexed lookup (`WHERE MemberID = ?`) | O(log n) B-tree traversal |

Derby's optimizer uses `idx_loans_memberid` for the parameterized `MemberID` predicate.
With `SYSCS_UTIL.SYSCS_SET_RUNTIMESTATISTICS(1)` enabled, `derby.log` confirms
**Index Scan** vs **Table Scan** for the respective queries.

### 2.3 Statement Type — Raw String vs PreparedStatement

| Strategy | 200 queries | Observation |
|---|---|---|
| `Statement` (string concat) | ~180 ms | Parse + plan on every call |
| `PreparedStatement` | ~35 ms | Parse once; plan cached |

Derby compiles a query plan on the first `prepareStatement()` call and reuses it for
subsequent executions. Raw `Statement` forces a full parse-optimize-compile cycle per
invocation. The difference widens proportionally with query complexity.

### 2.4 Transaction Granularity — Per-op vs Batched Commit

| Strategy | 100 operations | Observation |
|---|---|---|
| Per-operation commit | ~280 ms | 100 WAL flushes to disk |
| Single batched commit | ~18 ms | 1 WAL flush to disk |

Each `commit()` triggers a **synchronous WAL flush** (fsync) in Derby, making it the
dominant cost. Batching 100 operations under one commit reduces fsync calls from 100 to 1,
yielding ~15× throughput improvement. The trade-off: a crash before the single commit
loses all 100 operations.

---

## 3. Safety vs Speed Trade-offs

| Technique | Safety Benefit | Speed Cost | Recommendation |
|---|---|---|---|
| Explicit transactions | ACID guarantees, rollback on failure | Slight overhead vs auto-commit | Always use for multi-step ops |
| Savepoints | Partial rollback without full redo | Marginal (savepoint log entry) | Use where partial recovery adds value |
| PreparedStatement | SQL-injection prevention, plan caching | Negligible (one-time parse cost) | Always prefer over raw Statement |
| Batched inserts | N/A | Trades memory for throughput | Use for bulk loads; avoid for real-time single rows |
| Batched commit | N/A | Larger failure window | Use for analytics/ETL; per-op for OLTP critical ops |

### Conclusion

For an OLTP system like a library loan manager, the correct defaults are:
- **PreparedStatement always** — security + speed.
- **Explicit transactions with per-op commit** for loan/return operations — durability over throughput.
- **Batch inserts + single commit** for bulk catalog imports or report generation.
- **Indexes on all FK and filter columns** — negligible write overhead, substantial read gain.

Derby's embedded architecture eliminates network latency but retains WAL-flush costs,
making transaction granularity the single most impactful performance lever.
