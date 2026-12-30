package fixture;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

/** Deterministic workload for debugger tests. No network, external files or user data. */
public final class OrderService {
    enum Status { OPEN, SETTLED, REJECTED }
    static final class Order {
        final String id;
        final int quantity;
        final int cents;
        volatile Status status = Status.OPEN;

        Order(String id, int quantity, int cents) {
            this.id = id;
            this.quantity = quantity;
            this.cents = cents;
        }
    }

    private final BlockingQueue<Order> queue = new ArrayBlockingQueue<>(16);
    private final Map<String, Order> ledger = new ConcurrentHashMap<>();
    private final AtomicLong ticks = new AtomicLong();
    private volatile int revenue;
    private final ScheduledExecutorService timer =
            Executors.newSingleThreadScheduledExecutor(r -> new Thread(r, "shop-clock"));

    private static int price(int quantity, int cents, String note) {
        int subtotal = Math.multiplyExact(quantity, cents);
        if (quantity <= 0) throw new IllegalArgumentException("quantity");
        int discount = quantity >= 3 ? subtotal / 10 : 0;
        return subtotal - discount;
    }

    private static int price(Order order) {
        return price(order.quantity, order.cents, "fixture-local-only");
    }

    private void settle(Order order) {
        try {
            int charge = price(order);
            revenue = Math.addExact(revenue, charge);
            order.status = Status.SETTLED;
        } catch (IllegalArgumentException | ArithmeticException rejected) {
            order.status = Status.REJECTED;
        }
        ledger.put(order.id, order);
        System.out.println(order.id + " " + order.status + " " + revenue);
    }

    private void consume() {
        try {
            while (!Thread.currentThread().isInterrupted()) settle(queue.take());
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }

    private void run() throws Exception {
        Thread worker = new Thread(this::consume, "shop-worker");
        worker.start();
        timer.scheduleAtFixedRate(ticks::incrementAndGet, 0, 20, TimeUnit.MILLISECONDS);
        try (BufferedReader input = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            System.out.println("READY");
            for (String line; (line = input.readLine()) != null;) {
                if ("quit".equals(line)) break;
                if ("state".equals(line)) {
                    System.out.printf("STATE %d %d %d%n", ledger.size(), revenue, ticks.get());
                } else {
                    String[] fields = line.split(" ");
                    queue.put(new Order(fields[0], Integer.parseInt(fields[1]), Integer.parseInt(fields[2])));
                }
            }
        } finally {
            timer.shutdownNow();
            worker.interrupt();
            worker.join(5000);
            if (worker.isAlive()) throw new IllegalStateException("worker still paused");
            System.out.println("STOPPED");
        }
    }

    public static void main(String[] args) throws Exception {
        new Cart();
        new OrderService().run();
    }

    public static final class Cart {
        public int quantity;
    }
}
