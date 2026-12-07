package org.mandfer.practices.concurrency;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

public class OrderGeneratorSimulatorTest {

    @Test
    void should_add_new_orders_to_the_list(){
        BlockingQueue<Order> queue = new LinkedBlockingQueue<>();
        int ordersCount = 5;
        OrdersGeneratorSimulator producer = new OrdersGeneratorSimulator(queue, ordersCount);
        producer.run();

        assertEquals(ordersCount, queue.size(), "Orders queue is missing items.");

        Set<String> orderCodes = new HashSet<>(ordersCount);
        for(Order o: queue){
            assertTrue(orderCodes.add(o.code()));
        }

    }

    @Test
    void should_no_add_orders_for_zero_count(){
        BlockingQueue<Order> queue = new LinkedBlockingQueue<>();
        int ordersCount = 0;

        OrdersGeneratorSimulator producer = new OrdersGeneratorSimulator(queue, ordersCount);
        producer.run();

        assertEquals(queue.size(), 0);
    }

    @Test
    void producer_should_wait_when_queue_is_full() throws InterruptedException {
        int N = 5;
        int capacity = 2;

        BlockingQueue<Order> queue = new LinkedBlockingQueue<>(capacity);
        OrdersGeneratorSimulator producer = new OrdersGeneratorSimulator(queue, N);

        AtomicBoolean flagAfterRun = new AtomicBoolean();
        Thread pThread = Thread.ofVirtual().start(()->{
            producer.run();
            flagAfterRun.set(Thread.currentThread().isInterrupted());
        });

        awaitState(pThread, Thread.State.WAITING, Duration.ofSeconds(2));
        assertEquals(capacity, queue.size());

        pThread.interrupt();

        assertTrue(pThread.join(Duration.ofSeconds(2)));
        assertFalse(pThread.isAlive());
        assertTrue(flagAfterRun.get(), "producer must restore the interrupt flag");
        assertEquals(capacity, queue.size());
    }

    private static void awaitState(Thread t, Thread.State expected, Duration timeout) throws InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        while(t.getState() != expected){
            if (System.nanoTime() > deadline){
                fail("Thread " + t.getName() + " never reached " + expected + ", last state " + t.getState());
            }
            Thread.sleep(1);
        }
    }

}
