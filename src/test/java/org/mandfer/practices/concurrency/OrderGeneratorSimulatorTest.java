package org.mandfer.practices.concurrency;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

}
