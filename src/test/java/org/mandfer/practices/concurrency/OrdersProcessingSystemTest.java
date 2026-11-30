package org.mandfer.practices.concurrency;

import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

public class OrdersProcessingSystemTest {

    //@Test
    @RepeatedTest(50)
    void should_process_all_the_orders(){
        int N = 1000;
        int K = 10;

        ConcurrentHashMap<Order, Integer> concurrenceMapCounter = new ConcurrentHashMap<>();
        Consumer<Order> orderHandlerCount = order -> {
            concurrenceMapCounter.merge(order, 1, Integer::sum);
        };

        OrdersProcessingSystem ordersProcessingSystem = new OrdersProcessingSystem(N, K, orderHandlerCount);

        assertTimeoutPreemptively(Duration.ofSeconds(3),() -> ordersProcessingSystem.start());

        assertEquals(N, concurrenceMapCounter.size());
        for(Map.Entry<Order, Integer> entry : concurrenceMapCounter.entrySet()){
            assertEquals(1, entry.getValue(), "Oder processed more than once. "+entry.getKey());
        }
    }
}
