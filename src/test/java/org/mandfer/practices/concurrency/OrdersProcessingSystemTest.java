package org.mandfer.practices.concurrency;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

public class OrdersProcessingSystemTest {

    static final int N = 1000;
    static final int K = 10;
    static final Duration TIMEOUT = Duration.ofSeconds(3);

    private ConcurrentHashMap<Order, Integer> concurrenceMapCounter;
    private OrdersProcessingSystem ordersProcessingSystem;

    @BeforeEach
    void setUp(){
        concurrenceMapCounter = new ConcurrentHashMap<>();
        Consumer<Order>  orderHandlerCount = order -> concurrenceMapCounter.merge(order, 1, Integer::sum);
        ordersProcessingSystem = new OrdersProcessingSystem(N, K, orderHandlerCount, N+K);
    }

    @RepeatedTest(50)
    void should_process_all_the_orders_with_list(){
        assertTimeoutPreemptively(TIMEOUT, ordersProcessingSystem::start_with_list_of_consumers);
        assertEachOrderProcessedOnce();
    }

    @RepeatedTest(50)
    void should_process_all_the_orders_with_executors(){
        assertTimeoutPreemptively(TIMEOUT, ordersProcessingSystem::start_with_executor);
        assertEachOrderProcessedOnce();
    }

    private void assertEachOrderProcessedOnce() {
        assertEquals(N, concurrenceMapCounter.size());
        for(Map.Entry<Order, Integer> entry : concurrenceMapCounter.entrySet()){
            assertEquals(1, entry.getValue(), "Oder processed more than once. "+entry.getKey());
        }
    }

}
