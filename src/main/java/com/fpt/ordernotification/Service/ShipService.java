//business logic (build + send the message)
//build the shipping-confirmation payload and call sqsclient.sendmessage()
//injects the sqsclient
package com.fpt.ordernotification.Service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;
import software.amazon.awssdk.services.sqs.model.SendMessageResponse;
import java.util.Map;

@Service
public class ShipService {
    //we need an instance of sqsclient 
    private final SqsClient sqsClient;
    private final String queueUrl;
    private final ObjectMapper objectMapper; //Jackson serializer
    
    //use @Value to dynamically inject the value from application.properties
    public ShipService(SqsClient sqsClient, @Value("${aws.sqs.queue-url}") String queueUrl) { // Spring passes in the bean 
        this.sqsClient = sqsClient; //get the client 
        this.queueUrl = queueUrl; //get the queue
        this.objectMapper = new ObjectMapper();
    }

    //to send message as JSON, 
    //must serialize the Java string into JSON before passing it into sendMessage()
    //this done by using Jackson library
    
    //converts a plain text payload into structured JSON string and sends it 
    //currently have no body for ship request so simplified this first 
    public String sendShippingConfirmation(String orderId) {
        try { 
            //create a structure key-value map for JSON 
            Map<String, String> messagePayload = Map.of(
                "orderId", orderId,
                "status", "SHIPPED",
                "timestamp", String.valueOf(System.currentTimeMillis())
            );

            //convert Map into valid JSON String
            //Output format: {"status": "success", etc.}
            String jsonPayload = objectMapper.writeValueAsString(messagePayload);

            //send JSON string to sqs queue
            SendMessageRequest request = SendMessageRequest.builder()
                .queueUrl(queueUrl) //uses the injected URL
                .messageBody(jsonPayload)
                .build();
        
            SendMessageResponse response = sqsClient.sendMessage(request);
            return response.messageId(); //SQS gives each message an id

        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to build shipping message for order " + orderId, e);
        }
    }
}