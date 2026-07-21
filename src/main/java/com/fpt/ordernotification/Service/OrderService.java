package com.fpt.ordernotification.Service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

//import the repositories
import com.fpt.ordernotification.Repository.OrdersRepository;
import com.fpt.ordernotification.Repository.OrderItemsRepository;
import com.fpt.ordernotification.Repository.ProductsRepository;
import com.fpt.ordernotification.Repository.UsersRepository;

import com.fpt.ordernotification.Entity.Orders;
import com.fpt.ordernotification.Entity.OrderItems;
import com.fpt.ordernotification.Entity.Products;

import com.fpt.ordernotification.Dto.RequestOrderDto;
import com.fpt.ordernotification.Exception.InvalidOrderException;
import com.fpt.ordernotification.Exception.ResourceNotFoundException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class OrderService {
    //constructor injection, no @Autowired  needed
    private final OrdersRepository ordersRepository;
    private final ProductsRepository productsRepository;
    private final UsersRepository usersRepository;
    private final OrderItemsRepository orderItemsRepository;

    //constructor injection
    public OrderService(OrdersRepository ordersRepository, ProductsRepository productsRepository, UsersRepository usersRepository, OrderItemsRepository orderItemsRepository) {
        this.ordersRepository = ordersRepository;
        this.productsRepository = productsRepository;
        this.usersRepository = usersRepository;
        this.orderItemsRepository = orderItemsRepository;
    }

    //in production, it should return UUID type rather than void
    //writes to orders AND order_items, so the whole method is one transaction:
    //if the second insert fails the first is rolled back, so no order is ever left without its lines
    @Transactional
    public UUID createOrder(RequestOrderDto request) {
        //validate the request shape before touching the database
        if (request == null || request.userId() == null) {
            throw new InvalidOrderException("userId is required.");
        }
        if (request.items() == null || request.items().isEmpty()) {
            throw new InvalidOrderException("An order must contain at least one item.");
        }

        //validate user existence -- existsById, since the row itself is never used
        if (!usersRepository.existsById(request.userId())) {
            throw new ResourceNotFoundException("User not found with Id: " + request.userId());
        }

        //collapse duplicate productIds into one line each, summing their quantities
        //LinkedHashMap so the saved rows keep the order the client sent them in
        Map<UUID, Integer> quantityByProduct = new LinkedHashMap<>();
        for (RequestOrderDto.Item item : request.items()) {
            if (item.productId() == null) {
                throw new InvalidOrderException("Every item must have a productId.");
            }
            if (item.quantity() <= 0) {
                throw new InvalidOrderException("Quantity must be greater than zero for product " + item.productId());
            }
            quantityByProduct.merge(item.productId(), item.quantity(), Integer::sum);
        }

        //validate all products first (fail-fast approach)
        //one query for the whole cart, keeping the rows so the prices are already in hand
        //findAllById silently skips ids that do not exist, so check against what came back
        Map<UUID, Products> productsById = productsRepository.findAllById(quantityByProduct.keySet())
                .stream()
                .collect(Collectors.toMap(Products::getId, Function.identity()));

        for (UUID productId : quantityByProduct.keySet()) {
            if (!productsById.containsKey(productId)) {
                throw new ResourceNotFoundException("Product not found with Id: " + productId);
            }
        }

        //price the order from the products table, never from the client
        //has to happen before the save because orders.total_amount is NOT NULL
        BigDecimal totalAmount = BigDecimal.ZERO;
        for (Map.Entry<UUID, Integer> line : quantityByProduct.entrySet()) {
            BigDecimal unitPrice = productsById.get(line.getKey()).getPrice();
            totalAmount = totalAmount.add(unitPrice.multiply(BigDecimal.valueOf(line.getValue())));
        }

        //initialize the order with userId from Dto, mapped to the corresponding JPA Entity table
        //table 1: status defaults to PENDING on the entity, created_at/updated_at come from the database
        Orders order = new Orders();
        order.setUserId(request.userId());
        order.setTotalAmount(totalAmount);
        Orders savedOrder = ordersRepository.save(order);

        //table 2: order_items.order_id is a plain UUID column and not a @ManyToOne,
        //so JPA will not cascade the id -- the order must be saved first to get it
        List<OrderItems> orderItems = new ArrayList<>(quantityByProduct.size());
        for (Map.Entry<UUID, Integer> line : quantityByProduct.entrySet()) {
            OrderItems orderItem = new OrderItems();
            orderItem.setOrderId(savedOrder.getId());
            orderItem.setProductId(line.getKey());
            orderItem.setQuantity(line.getValue());
            orderItem.setUnitPrice(productsById.get(line.getKey()).getPrice());
            orderItems.add(orderItem);
        }
        orderItemsRepository.saveAll(orderItems);

        return savedOrder.getId();
    }
}
