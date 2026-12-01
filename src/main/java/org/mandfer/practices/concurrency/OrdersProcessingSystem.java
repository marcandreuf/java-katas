package org.mandfer.practices.concurrency;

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

    public OrdersProcessingSystem(int numOrders, int numConsumers, Consumer<Order> orderHandler){
        this.numOrders = numOrders;
        this.numConsumers = numConsumers;
        this.orderHandler = orderHandler;
    }
    
    static void main(String[] args){
        ConcurrentHashMap<Order, Integer> concurrenceMapCounter = new ConcurrentHashMap<>();
        Consumer<Order> orderHandlerCount = order -> concurrenceMapCounter.merge(order, 1, Integer::sum);
        OrdersProcessingSystem ordersProcessingSystem = new OrdersProcessingSystem(
                1000, 10, orderHandlerCount);
        try {
            ordersProcessingSystem.start_with_list_of_consumers();
        } catch (InterruptedException e) {
            System.out.println("The system got interrupted.");
            throw new RuntimeException(e);
        }
    }

    public void start_with_executor() throws InterruptedException{
        //Create queue
        BlockingQueue<Order> queue = new LinkedBlockingQueue<>(numOrders+numConsumers);

        List<Future<?>> consumerResults = new ArrayList<>();
        ThreadFactory tFactory = Thread.ofVirtual().name("consumer-",0).factory();
        ThreadFactory pFactory = Thread.ofVirtual().name("producer-", 0).factory();
        try(var consumerExecutor = Executors.newThreadPerTaskExecutor(tFactory);
            var producerExecutor = Executors.newThreadPerTaskExecutor(pFactory) ){

            for(int i=0;i<numConsumers;i++){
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
            }finally {
                //Put stopping pills to the queue to stop the consumers
                for(int i=0;i<numConsumers;i++){
                    System.out.println("Adding stop pill "+i);
                    queue.add(OrderProcessor.STOP_PILL);
                }
            }
        }

        for(Future<?> cFuture: consumerResults){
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

    public void start_with_list_of_consumers() throws InterruptedException{
        //Create queue
        BlockingQueue<Order> queue = new LinkedBlockingQueue<>(numOrders+numConsumers);

        //Start virtual consumer threads
        List<Thread> consumers = new ArrayList<>(numConsumers);
        for(int i = 0 ; i<numConsumers; i++){
            OrderProcessor queueConsumer = new OrderProcessor(queue, orderHandler);
            Thread cthread = Thread.ofVirtual().name("C"+i).start(queueConsumer);
            consumers.add(cthread);
        }

        //Start the producer
        OrdersGeneratorSimulator queueProducer = new OrdersGeneratorSimulator(queue, numOrders);
        Thread pThread = Thread.ofVirtual().name("producer").start(queueProducer);
        System.out.println("Producer started ...");
        pThread.join();
        System.out.println("Producer stopped.");

        //Put stopping pills to the queue to stop the consumers
        for(int i=0;i<numConsumers;i++){
            System.out.println("Adding stop pill "+i);
            queue.add(OrderProcessor.STOP_PILL);
        }

        // Wait for every consumer to finish.
        for(Thread cThread: consumers){
            cThread.join();
            System.out.println("Consumer: "+cThread.getName()+" finished.");
        }
    }
}
