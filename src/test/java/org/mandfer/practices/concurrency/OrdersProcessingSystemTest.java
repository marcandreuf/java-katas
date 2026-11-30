package org.mandfer.practices.concurrency;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class OrdersProcessingSystemTest {

    @Test
    void should_process_all_the_orders(){

        ConcurrentHashMap<Order, Integer> concurrenceMapCounter = new ConcurrentHashMap<>();
        Consumer<Order> orderHandlerCount = order -> {
            concurrenceMapCounter.merge(order, 1, Integer::sum);
        };

        OrdersProcessingSystem ordersProcessingSystem =
                new OrdersProcessingSystem(10, 3, orderHandlerCount);
        ordersProcessingSystem.start();

        assertEquals(10, concurrenceMapCounter.size());
        for(Map.Entry<Order, Integer> entry : concurrenceMapCounter.entrySet()){
            assertEquals(1, entry.getValue(), "Oder processed more than once. "+entry.getKey());
        }
    }
}
