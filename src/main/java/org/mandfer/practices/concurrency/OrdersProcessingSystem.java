package org.mandfer.practices.concurrency;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.function.Consumer;

/**
 *
 * @author marcandreuf
 */
public class OrdersProcessingSystem {

    private final int numOrders;
    private final int numConsumers;
    private final Consumer<Order> orderHandler;
    private int queueCapacity = 10;

    public OrdersProcessingSystem(int numOrders, int numConsumers,
                                  Consumer<Order> orderHandler, int queueCapacity) {
        this.numOrders = numOrders;
        this.numConsumers = numConsumers;
        this.orderHandler = orderHandler;
        this.queueCapacity = queueCapacity;
    }

    static void main(String[] args) throws InterruptedException {
        int numOrders = 1000;
        int numConsumers = 1000;
        int sleepTime = 10;
        int queueCapacity = 10;
        Consumer<Order> orderPrintHandler = order -> {
            try {
                Thread.sleep(sleepTime);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            //System.out.println(order.code());
        };
        OrdersProcessingSystem ordersProcessingSystem =
                new OrdersProcessingSystem(numOrders, numConsumers,
                        orderPrintHandler, queueCapacity);
        long startTime = System.nanoTime();
        ordersProcessingSystem.start_with_executor();
        long endTime = System.nanoTime();
        Duration eDuration = Duration.ofNanos(endTime - startTime);
        System.out.println("numOrders=" + numOrders + ", numConsumers=" + numConsumers + ", sleepTime=" + sleepTime + ": " + eDuration.toMillis() + " ms");
    }

    public void start_with_executor() throws InterruptedException {
        //Create queue
        BlockingQueue<Order> queue = new LinkedBlockingQueue<>(queueCapacity);

        List<Future<?>> consumerResults = new ArrayList<>();
        ThreadFactory tFactory = Thread.ofVirtual().name("consumer-", 0).factory();
        ThreadFactory pFactory = Thread.ofVirtual().name("producer-", 0).factory();
        try (var consumerExecutor = Executors.newThreadPerTaskExecutor(tFactory);
             var producerExecutor = Executors.newThreadPerTaskExecutor(pFactory)) {

            for (int i = 0; i < numConsumers; i++) {
                OrderProcessor orderProcessor = new OrderProcessor(queue, orderHandler);
                Future<?> cResult = consumerExecutor.submit(orderProcessor);
                consumerResults.add(cResult);
            }

            OrdersGeneratorSimulator producer = new OrdersGeneratorSimulator(queue, numOrders);
            Future<?> producerResult = producerExecutor.submit(producer);
            try {
                producerResult.get();
            } catch (ExecutionException e) {
                throw new RuntimeException(e.getCause());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw e;
            } finally {
                //Do not add pills if the main thread is interrupted
                if (!Thread.currentThread().isInterrupted()) {
                    //Put stopping pills to the queue to stop the consumers
                    for (int i = 0; i < numConsumers; i++) {
                        //System.out.println("Adding stop pill "+i);
                        try {
                            queue.put(OrderProcessor.STOP_PILL);
                        } catch (InterruptedException ex) {
                            // This is to inform the close that the thread if interrupted.
                            Thread.currentThread().interrupt();
                            throw ex;
                        }
                    }
                }else{
                    Thread.currentThread().interrupt();
                }
            }
        }

        for (Future<?> cFuture : consumerResults) {
            try {
                cFuture.get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw e;
            } catch (ExecutionException e) {
                throw new RuntimeException(e.getCause());
            }
        }
    }

    public void start_with_list_of_consumers() throws InterruptedException {
        //Create queue
        BlockingQueue<Order> queue = new LinkedBlockingQueue<>(numOrders + numConsumers);

        //Start virtual consumer threads
        List<Thread> consumers = new ArrayList<>(numConsumers);
        for (int i = 0; i < numConsumers; i++) {
            OrderProcessor queueConsumer = new OrderProcessor(queue, orderHandler);
            Thread cthread = Thread.ofVirtual().name("C" + i).start(queueConsumer);
            consumers.add(cthread);
        }

        //Start the producer
        OrdersGeneratorSimulator queueProducer = new OrdersGeneratorSimulator(queue, numOrders);
        Thread pThread = Thread.ofVirtual().name("producer").start(queueProducer);
        System.out.println("Producer started ...");
        pThread.join();
        System.out.println("Producer stopped.");

        //Put stopping pills to the queue to stop the consumers
        for (int i = 0; i < numConsumers; i++) {
            System.out.println("Adding stop pill " + i);
            queue.add(OrderProcessor.STOP_PILL);
        }

        // Wait for every consumer to finish.
        for (Thread cThread : consumers) {
            cThread.join();
            System.out.println("Consumer: " + cThread.getName() + " finished.");
        }
    }
}
