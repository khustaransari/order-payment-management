# Reserving the last unit

Two shoppers see one unit available. Each requests one. Both requests can be valid, but accepting both would oversell the item.

## Reservation contract

One StockItem represents one SKU. Its owner must share that object across callers. A positive request within the available quantity decrements stock and returns true. Insufficient stock returns false. Negative initial stock and nonpositive requests throw IllegalArgumentException.

```mermaid
classDiagram
    class StockItem {
        -int available
        +reserve(int quantity) boolean
        +available() int
    }
```

## Where the race happens

If both workers check stock before either decrements it, both can see one unit. Synchronizing the entire check and decrement on the shared object makes the second worker wait. It sees zero when it acquires the monitor. The reader acquires the same monitor to observe completed writes. Different SKU objects can progress independently.

## What changes with two application pods?

Each pod has its own heap and can accept what it believes is the last unit. The PostgreSQL implementation makes both pods update the same stock row. Under Read Committed, the second update waits for the first transaction and then checks the stock condition against the committed row. If the first transaction commits, the second finds zero units. If it rolls back, the second can reserve the unit.

The reservation ID is a unique key. A concurrent retry waits for the first transaction to settle. When that transaction commits, the retry reads the saved outcome. If it rolls back, the retry can acquire the key and process the request. The stock change and receipt share one transaction. A committed rejection also remains stable if stock is replenished later.

The Java Spring Boot endpoint can invoke the function via JDBC with bound parameters. A Node.js service could invoke the same function with a parameterized query using its PostgreSQL client. The database enforces the invariant in either deployment. Use Read Committed for this workflow. At higher isolation levels, callers must handle serialization failures by retrying the complete transaction.

## Interview follow-ups

- **Would a volatile counter be enough?** Visibility alone cannot make the stock check and subsequent decrement one operation.
- **What if a success response gets lost?** Retry with the same UUID and inputs. The receipt returns the committed outcome without another stock change.
- **Why lock one SKU at a time?** Independent SKUs can serve concurrent requests. Orders spanning several SKUs need a separate all-or-nothing transaction and consistent lock ordering.
