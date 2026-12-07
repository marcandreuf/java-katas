package org.mandfer.practices.concurrency;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

public class OrdersProcessingSystemBackpressureTest {
    static final Duration TIMEOUT = Duration.ofSeconds(3);
    private ConcurrentHashMap<Order, Integer> concurrenceMapCounter;

    static Stream<Arguments> backPressureArgs() {
        List<Arguments> rows = List.of(
                //                       N   ,   K   , capacity
                Arguments.of(1000, 10, 2), // small queue: producer should block
                Arguments.of(1000, 10, 1), // smallest legal capacity
                Arguments.of(100, 1000, 2), // more consumers than orders
                Arguments.of(1000, 1, 2) //Single consumer
        );
        return rows.stream().flatMap(row-> IntStream.range(0, 50).mapToObj(i->row));
    }

    @ParameterizedTest(name= "N={0}, K={1}, capacity={2}, [{index}]")
    @MethodSource("backPressureArgs")
    void should_process_all_the_orders_with_backpressure(int n, int k, int capacity){
        concurrenceMapCounter = new ConcurrentHashMap<>();
        Consumer<Order>  orderHandlerCount = order -> concurrenceMapCounter.merge(order, 1, Integer::sum);
        OrdersProcessingSystem ordersProcessingSystem = new OrdersProcessingSystem(n, k, orderHandlerCount, capacity);

        assertTimeoutPreemptively(TIMEOUT, ordersProcessingSystem::start_with_executor);

        assertEquals(n, concurrenceMapCounter.size());
        for(Map.Entry<Order, Integer> entry : concurrenceMapCounter.entrySet()){
            assertEquals(1, entry.getValue(), "Oder processed more than once. "+entry.getKey());
        }
    }
}
