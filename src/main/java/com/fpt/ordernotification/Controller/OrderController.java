package com.fpt.ordernotification.Controller;

import org.springframework.web.bind.annotation.PostMapping; //POST
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.GetMapping; //GET
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.ResponseEntity;
import com.fpt.ordernotification.Service.ShipService; //import the service layer into controller layer
import com.fpt.ordernotification.Service.OrderService;
import com.fpt.ordernotification.Service.OrderQueueProducer;
import com.fpt.ordernotification.Dto.RequestOrderDto;
import com.fpt.ordernotification.Dto.ResponseOrderDto;
import com.fpt.ordernotification.Dto.OrderStatusDto;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;

//controller for Order Notification System
@RestController
@RequestMapping("/orders") //for the shared base route
public class OrderController {
    //define the priave service variable
    private final ShipService shipService;
    private final OrderService orderService;
    //injected here, not into OrderService, so the enqueue can happen after the commit
    private final OrderQueueProducer orderQueueProducer;

    //create a constructor (spring implicitly injects the services here)
    public OrderController(ShipService shipService, OrderService orderService, OrderQueueProducer orderQueueProducer) {
        this.shipService = shipService;
        this.orderService = orderService;
        this.orderQueueProducer = orderQueueProducer;
    }

    //POST /orders -- @RequestBody deserializes the JSON body into the record, and @Valid is
    //what runs RequestOrderDto's constraints; without it they are inert and bad payloads pass
    @PostMapping()
    public ResponseEntity<ResponseOrderDto> createOrder(@Valid @RequestBody RequestOrderDto request) {
        ResponseOrderDto created = orderService.createOrder(request);

        //after the commit, never inside it: a rollback would leave a message pointing at
        //an order that never existed. if this throws, the order is left PENDING
        orderQueueProducer.enqueue(created.id());

        //202, not 201: the row exists but stock is untouched, so status is still provisional.
        //Location points at /status, where the outcome shows up -- there is no GET /orders/{id}.
        return ResponseEntity
            .accepted()
            .location(URI.create("/orders/" + created.id() + "/status"))
            .body(created);
    }

    //POST /orders/{id}/ship -- inherits + additional suffix
    @PostMapping("/{id}/ship")
    public ResponseEntity<String> shipOrder(@PathVariable("id") String orderId) { //dynamic variable 
        return ResponseEntity.ok(
            shipService.sendShippingConfirmation(orderId));
    }
    //ResponseEntity gives explicit control over status code, headers and body -- preferred
    //once an endpoint does real work and can return more than one status

    //GET /orders/{id}/status -- typed as UUID so Spring rejects a malformed id at the
    //boundary with a 400; success is always 200, and the 404 comes from GlobalExceptionHandler
    @GetMapping("/{id}/status")
    public OrderStatusDto getShippingStatus(@PathVariable("id") UUID orderId) {
        return orderService.getOrderStatus(orderId);
    }
    
}
