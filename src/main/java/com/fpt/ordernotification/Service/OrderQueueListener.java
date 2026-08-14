package com.fpt.ordernotification.Service;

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

    public OrderQueueListener(OrderProcessorService orderProcessorService) {
        this.orderProcessorService = orderProcessorService;
    }

    //the starter's Jackson converter deserializes the body, so the processor never sees JSON.
    //returning deletes the message, throwing leaves it for redelivery -- that is the whole
    //reason business outcomes are caught here and everything else is not
    @SqsListener("${aws.sqs.order-queue-url}")
    public void listenToOrderQueue(OrderMessageDto command) {
        log.info("Received order {} from OrderQueue", command.orderId());

        try {
            orderProcessorService.processOrder(command.orderId());
        } catch (InsufficientStockException e) {
            //out of stock is a settled outcome, not a delivery failure: delete the message
            log.warn("Order {} could not be fulfilled: {}", command.orderId(), e.getMessage());
            orderProcessorService.markFailed(command.orderId());
        }
        //infra errors propagate on purpose -- the work never happened, so redeliver, then OrderDLQ
    }

}
