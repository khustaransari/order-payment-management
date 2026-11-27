package inventory;

import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public final class StockItemTest {
    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void expectInvalid(Runnable operation) {
        try {
            operation.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Expected invalid quantity");
    }

    private static void raceForLastUnit() throws Exception {
        var stock = new StockItem(1);
        var start = new CyclicBarrier(2);
        Callable<Boolean> order = () -> {
            start.await(5, TimeUnit.SECONDS);
            return stock.reserve(1);
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(order);
            var second = pool.submit(order);
            boolean firstAccepted = first.get(5, TimeUnit.SECONDS);
            boolean secondAccepted = second.get(5, TimeUnit.SECONDS);
            check(firstAccepted != secondAccepted, "Exactly one order must succeed");
            check(stock.available() == 0, "The last unit must be consumed");
        }
    }

    public static void main(String[] args) throws Exception {
        expectInvalid(() -> new StockItem(-1));
        var stock = new StockItem(3);
        expectInvalid(() -> stock.reserve(0));
        expectInvalid(() -> stock.reserve(-1));
        check(!stock.reserve(4), "Insufficient stock must be rejected");
        check(stock.available() == 3, "Rejected requests must preserve stock");
        check(stock.reserve(2) && stock.reserve(1), "Available stock must be reservable");
        check(!stock.reserve(1) && stock.available() == 0, "Sold-out stock must remain zero");
        for (int trial = 0; trial < 100; trial++) {
            raceForLastUnit();
        }
        System.out.println("PASS: quantity boundaries and 100 two-order races");
    }
}
