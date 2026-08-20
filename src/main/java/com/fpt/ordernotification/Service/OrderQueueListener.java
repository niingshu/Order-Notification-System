package com.fpt.ordernotification.Service;

import com.fpt.ordernotification.Constant.OrderStatus;
import com.fpt.ordernotification.Dto.OrderMessageDto;
import com.fpt.ordernotification.Exception.InsufficientStockException;
import io.awspring.cloud.sqs.annotation.SqsListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

//only registered when the worker profile is active. without it the listener does not
//exist at all -- no error, no log, which looks exactly like an empty queue
@Component
@Profile("worker")
public class OrderQueueListener {
    private static final Logger log = LoggerFactory.getLogger(OrderQueueListener.class);

    private final OrderProcessorService orderProcessorService;
    private final OrderEventPublisher orderEventPublisher;

    public OrderQueueListener(OrderProcessorService orderProcessorService, OrderEventPublisher orderEventPublisher) {
        this.orderProcessorService = orderProcessorService;
        this.orderEventPublisher = orderEventPublisher;
    }

    //the starter's Jackson converter deserializes the body, so the processor never sees JSON.
    //returning deletes the message, throwing leaves it for redelivery -- that is the whole
    //reason business outcomes are caught here and everything else is not
    @SqsListener("${aws.sqs.order-queue-url}")
    public void listenToOrderQueue(OrderMessageDto command) {
        log.info("Received order {} from OrderQueue", command.orderId());

        String outcome;
        try {
            outcome = orderProcessorService.processOrder(command.orderId());
        } catch (InsufficientStockException e) {
            //out of stock is a settled outcome, not a delivery failure: delete the message
            log.warn("Order {} could not be fulfilled: {}", command.orderId(), e.getMessage());
            orderProcessorService.markFailed(command.orderId());
            outcome = OrderStatus.FAILED;
        }
        //infra errors propagate on purpose -- the work never happened, so redeliver, then OrderDLQ

        //published out here because this method is not @Transactional, so both branches above
        //have committed by now. inside processOrder a rollback could still emit ORDER_CONFIRMED
        //for an order that no longer exists
        try {
            orderEventPublisher.publish(command.orderId(), outcome);
        } catch (RuntimeException e) {
            //the status write already committed, so failing the message would DLQ an order that
            //processed correctly. the notification is dropped; an outbox table is the real fix
            log.error("Order {} is {} but publishing the event failed", command.orderId(), outcome, e);
        }
    }

}
