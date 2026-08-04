package com.fpt.ordernotification.Service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

//import the repositories
import com.fpt.ordernotification.Repository.OrdersRepository;
import com.fpt.ordernotification.Repository.OrderItemsRepository;
import com.fpt.ordernotification.Repository.UsersRepository;

import com.fpt.ordernotification.Entity.Orders;
import com.fpt.ordernotification.Entity.OrderItems;

import com.fpt.ordernotification.Dto.RequestOrderDto;
import com.fpt.ordernotification.Dto.ResponseOrderDto;
import com.fpt.ordernotification.Dto.OrderStatusDto;
import com.fpt.ordernotification.Dto.ProductCacheDto;
import com.fpt.ordernotification.Exception.InvalidOrderException;
import com.fpt.ordernotification.Exception.ResourceNotFoundException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class OrderService {
    //constructor injection, no @Autowired  needed
    private final OrdersRepository ordersRepository;
    private final InventoryCacheService inventoryCacheService;
    private final UsersRepository usersRepository;
    private final OrderItemsRepository orderItemsRepository;

    //constructor injection
    //product access now goes through InventoryCacheService (cache-aside) instead of
    //ProductsRepository directly, so the cache proxy sits between us and Postgres
    public OrderService(OrdersRepository ordersRepository, InventoryCacheService inventoryCacheService, UsersRepository usersRepository, OrderItemsRepository orderItemsRepository) {
        this.ordersRepository = ordersRepository;
        this.inventoryCacheService = inventoryCacheService;
        this.usersRepository = usersRepository;
        this.orderItemsRepository = orderItemsRepository;
    }

    //returns the full order representation, so a client never has to follow up
    //with a GET just to see what it created
    //writes to orders AND order_items, so the whole method is one transaction:
    //if the second insert fails the first is rolled back, so no order is ever left without its lines
    @Transactional
    public ResponseOrderDto createOrder(RequestOrderDto request) {
        //validate the request shape before touching the database
        //@Valid on the controller already rejects malformed payloads over HTTP; these
        //checks stay because the service is also reachable from non-HTTP callers
        //(a future SQS consumer), where no bean validation runs at all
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

        //fetch each product through the cache: Redis first, Postgres only on a miss
        //getProduct throws ResourceNotFoundException for ids that do not exist,
        //so the separate existence check is no longer needed here
        Map<UUID, ProductCacheDto> productsById = new HashMap<>();
        for (UUID productId : quantityByProduct.keySet()) {
            productsById.put(productId, inventoryCacheService.getProduct(productId));
        }

        //price the order from the products table, never from the client
        //has to happen before the save because orders.total_amount is NOT NULL
        BigDecimal totalAmount = BigDecimal.ZERO;
        for (Map.Entry<UUID, Integer> line : quantityByProduct.entrySet()) {
            BigDecimal unitPrice = productsById.get(line.getKey()).price();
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
            orderItem.setUnitPrice(productsById.get(line.getKey()).price());
            orderItems.add(orderItem);
        }
        List<OrderItems> savedItems = orderItemsRepository.saveAll(orderItems);

        //build the response from what we already have in hand -- no re-read of the
        //order or its lines, so returning the full shape costs no extra queries
        List<ResponseOrderDto.Item> responseItems = new ArrayList<>(savedItems.size());
        for (OrderItems savedItem : savedItems) {
            responseItems.add(new ResponseOrderDto.Item(
                    savedItem.getProductId(),
                    savedItem.getQuantity(),
                    savedItem.getUnitPrice()));
        }

        return new ResponseOrderDto(
                savedOrder.getId(),
                savedOrder.getUserId(),
                savedOrder.getStatus(),
                savedOrder.getTotalAmount(),
                savedOrder.getCreatedAt(),
                responseItems);
    }

    //read-only: no dirty-checking or flush on the way out
    @Transactional(readOnly = true)
    public OrderStatusDto getOrderStatus(UUID orderId) {
        if (orderId == null) {
            throw new InvalidOrderException("orderId is required.");
        }

        //throw rather than defaulting to an "UNKNOWN" status -- a 200 for an order
        //that does not exist leaves a polling client waiting on it forever
        Orders order = ordersRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found with Id: " + orderId));

        return new OrderStatusDto(order.getId(), order.getStatus(), order.getUpdatedAt());
    }
}
