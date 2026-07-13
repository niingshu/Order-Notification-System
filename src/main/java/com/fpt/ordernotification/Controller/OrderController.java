package com.fpt.ordernotification.Controller;

import org.springframework.web.bind.annotation.PostMapping; //POST
import org.springframework.web.bind.annotation.GetMapping; //GET
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

//controller for Order Notification System
@RestController
@RequestMapping("/orders") //for the shared base route
public class OrderController {
    
    //POST /orders -- inherits from base route
    @PostMapping() 
    public String createOrder() {
        return "POST: order";
    }

    //POST /orders/{id}/ship -- inherits + additional suffix
    @PostMapping("/{id}/ship")
    public String shipOrder(@PathVariable("id") String orderId) { //dynamic variable 
        return "Shipping Order " + orderId; //this should send a JSON message to AWS SQS 
    }
    //ResponseEntity<String> returns ResponseEntity.ok(something)
    //explicit control over status code, headers and body
    //preferred once the endpoint does real work and needs to return different status

    @GetMapping("/{id}/status")
    public String getShippingStatus(@PathVariable("id") String itemId) {
        return "Status " + itemId;
    }
    
}
