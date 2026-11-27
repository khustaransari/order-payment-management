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

Each pod has its own heap. Each could accept the same last unit. The next milestone moves the decision to a PostgreSQL row keyed by SKU. A conditional update decrements stock only if enough units remain. The affected-row count determines success. The test will race two independent database connections against one unit and verify the committed outcome.

## Interview follow-ups

- **Would a volatile counter be enough?** Visibility alone cannot make the stock check and subsequent decrement one operation.
- **What if a success response gets lost?** Retrying this version could consume more stock. A durable reservation ID and its outcome must commit with the decrement. A retry with the same ID and payload can then recover the original result.
- **Why lock one SKU at a time?** Independent SKUs can serve concurrent requests. Orders spanning several SKUs need a separate all-or-nothing transaction and consistent lock ordering.
