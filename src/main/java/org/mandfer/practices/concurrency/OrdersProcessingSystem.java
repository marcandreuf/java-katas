package org.mandfer.practices.concurrency;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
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
    
//    static void main(String[] args){
//        OrdersProcessingSystem ordersProcessingSystem = new OrdersProcessingSystem();
//        ordersProcessingSystem.start();
//    }
    

    public void start() {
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
        try {
            pThread.join();
            System.out.println("Producer stopped.");
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        }

        //Put stopping pills to the queue to stop the consumers
        for(int i=0;i<numConsumers;i++){
            System.out.println("Adding stop pill "+i);
            queue.add(OrderProcessor.STOP_PILL);
        }

        // Wait for every consumer to finish.
        try {
            for(Thread cThread: consumers){
                cThread.join();
                System.out.println("Consumer: "+cThread.getName()+" finished.");
            }
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        }
    }
}
