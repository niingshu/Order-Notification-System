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

    //create a constructor (spring implicitly injects the services here)
    public OrderController(ShipService shipService, OrderService orderService) {
        this.shipService = shipService;
        this.orderService = orderService;
    }

    //POST /orders -- inherits from base route
    //@RequestBody tells Spring to deserialize the JSON body into the record
    //@Valid is what actually runs the constraints declared on RequestOrderDto;
    //without it the annotations are inert and bad payloads reach the service
    @PostMapping()
    public ResponseEntity<ResponseOrderDto> createOrder(@Valid @RequestBody RequestOrderDto request) {
        ResponseOrderDto created = orderService.createOrder(request);

        //201 Created + a Location header pointing at the new resource
        //body is the full order, so the client does not need a follow-up GET
        return ResponseEntity
            .created(URI.create("/orders/" + created.id()))
            .body(created);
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

    //GET /orders/{id}/status
    //typed as UUID, not String: Spring rejects a malformed id at the boundary with
    //a 400 instead of letting it travel down into the service
    //no ResponseEntity wrapper -- success is always 200, and the 404 for an unknown
    //order comes from GlobalExceptionHandler
    @GetMapping("/{id}/status")
    public OrderStatusDto getShippingStatus(@PathVariable("id") UUID orderId) {
        return orderService.getOrderStatus(orderId);
    }
    
}
