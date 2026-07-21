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
import com.fpt.ordernotification.Dto.RequestOrderDto;
import java.net.URI;
import java.util.Map;
import java.util.UUID;

//controller for Order Notification System
@RestController
@RequestMapping("/orders") //for the shared base route
public class OrderController {
    //define the priave service variable
    private final ShipService shipService;
    private final OrderService orderService;

    //create a constructor (spring implicitly injects the services here)
    public OrderController(ShipService shipService, OrderService orderService) {
        this.shipService = shipService;
        this.orderService = orderService;
    }

    //POST /orders -- inherits from base route
    //@RequestBody tells Spring to deserialize the JSON body into the record
    @PostMapping()
    public ResponseEntity<Map<String, UUID>> createOrder(@RequestBody RequestOrderDto request) {
        UUID orderId = orderService.createOrder(request);

        //201 Created + a Location header pointing at the new resource
        return ResponseEntity
            .created(URI.create("/orders/" + orderId))
            .body(Map.of("orderId", orderId));
    }

    //POST /orders/{id}/ship -- inherits + additional suffix
    @PostMapping("/{id}/ship")
    public ResponseEntity<String> shipOrder(@PathVariable("id") String orderId) { //dynamic variable 
        return ResponseEntity.ok(
            shipService.sendShippingConfirmation(orderId));
    }
    //ResponseEntity<String> returns ResponseEntity.ok(something)
    //explicit control over status code, headers and body
    //preferred once the endpoint does real work and needs to return different status

    @GetMapping("/{id}/status")
    public String getShippingStatus(@PathVariable("id") String itemId) {
        return "Status " + itemId;
    }
    
}
