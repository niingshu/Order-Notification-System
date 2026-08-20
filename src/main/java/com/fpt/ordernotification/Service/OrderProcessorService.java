package com.fpt.ordernotification.Service;

import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.fpt.ordernotification.Constant.OrderStatus;
import com.fpt.ordernotification.Entity.OrderItems;
import com.fpt.ordernotification.Entity.Orders;
import com.fpt.ordernotification.Exception.InsufficientStockException;
import com.fpt.ordernotification.Exception.ResourceNotFoundException;
import com.fpt.ordernotification.Repository.OrdersRepository;
import com.fpt.ordernotification.Repository.OrderItemsRepository;
import com.fpt.ordernotification.Repository.ProductsRepository;

@Service
public class OrderProcessorService {
    private static final Logger log = LoggerFactory.getLogger(OrderProcessorService.class);

    private final OrdersRepository ordersRepository;
    private final OrderItemsRepository orderItemsRepository;
    private final ProductsRepository productsRepository;

    public OrderProcessorService(OrdersRepository ordersRepository, OrderItemsRepository orderItemsRepository, ProductsRepository productsRepository) {
        this.ordersRepository = ordersRepository;
        this.orderItemsRepository = orderItemsRepository;
        this.productsRepository = productsRepository;
    }

    //returns the status the order ended on. void would make "confirmed it" and "skipped it,
    //it was already FAILED" indistinguishable to the caller, which then publishes the wrong event
    @Transactional
    public String processOrder(UUID orderId) {
        //the row lock serialises two workers racing on the same order
        Orders order = ordersRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order " + orderId + " does not exist"));

        //at-least-once delivery: a redelivery must not deduct twice
        if (!OrderStatus.PENDING.equals(order.getStatus())) {
            log.info("Order {} is already {}, skipping", orderId, order.getStatus());
            return order.getStatus();
        }

        //Orders has no @OneToMany, so the lines need their own repository
        List<OrderItems> items = orderItemsRepository.findByOrderId(orderId);

        for (OrderItems item : items) {
            //0 rows = stock < quantity. throwing (not returning) is what rolls back earlier lines
            int updated = productsRepository.deductStock(item.getProductId(), item.getQuantity());
            if (updated == 0) {
                throw new InsufficientStockException(
                        "Product " + item.getProductId() + " has fewer than " + item.getQuantity() + " in stock");
            }
        }

        //same transaction as the deducts, so stock and status can't disagree.
        //FAILED belongs in markFailed() -- written here, the rollback would erase it
        order.setStatus(OrderStatus.CONFIRMED);
        log.info("Order {} confirmed, {} line(s) deducted", orderId, items.size());
        return OrderStatus.CONFIRMED;
    }

    @Transactional
    public void markFailed(UUID orderId) {
        //own transaction: processOrder()'s is already rolled back. only works because the
        //listener is NOT @Transactional, else this joins a rollback-only one and dies

        //no lock needed -- the row is free and writing FAILED twice is harmless
        Orders order = ordersRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order " + orderId + " does not exist"));

        //managed entity, so the dirty check flushes at commit -- no save() needed
        order.setStatus(OrderStatus.FAILED);
        log.warn("Order {} marked FAILED", orderId);
    }
}
