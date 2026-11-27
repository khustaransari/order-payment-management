package inventory;

/** Inventory for one SKU shared by callers in one JVM. */
public final class StockItem {
    private int available;

    public StockItem(int initialQuantity) {
        if (initialQuantity < 0) {
            throw new IllegalArgumentException("Initial stock must be nonnegative");
        }
        available = initialQuantity;
    }

    public synchronized boolean reserve(int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Reservation quantity must be positive");
        }
        if (quantity > available) {
            return false;
        }
        available -= quantity;
        return true;
    }

    public synchronized int available() {
        return available;
    }
}
