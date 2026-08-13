package com.fpt.ordernotification.Service;

import org.springframework.stereotype.Service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;
import software.amazon.awssdk.services.sqs.model.SendMessageResponse;
import java.util.Map;
import java.util.UUID;

@Service
public class OrderQueueProducer {
    //the only record that a message actually went out -- nothing else logs the send
    private static final Logger log = LoggerFactory.getLogger(OrderQueueProducer.class);

    //we need instance of sqsclient
    private final SqsClient sqsClient;
    private final String queueOrderUrl;
    private final ObjectMapper objectMapper; //Jackson serializer

    //use @Value to dynamically inject the value from application.properties
    public OrderQueueProducer(SqsClient sqsClient, @Value("${aws.sqs.order-queue-url}") String queueOrderUrl) { // Spring passes in the bean 
        this.sqsClient = sqsClient; //get the client 
        this.queueOrderUrl = queueOrderUrl; //get the queue
        this.objectMapper = new ObjectMapper();
    }

    //void: the caller has no use for the message id, so it is logged here instead
    //we want to enqueue the message orderQueueProducer.enqueue(created.id()) to our queueOrdrUrl
    //create is ResponseOrderDto object; id is uuid
    public void enqueue(UUID orderId) {
        try {
            //create a structure key-value for JSON
            Map<String, String> messageEnqueue = Map.of(
                "orderId", orderId.toString()
            );
            
            //convert Map into valid JSON String 
            String jsonPayload = objectMapper.writeValueAsString(messageEnqueue);

            //send JSON string to sqs queue
            SendMessageRequest request = SendMessageRequest.builder()
                .queueUrl(queueOrderUrl)
                .messageBody(jsonPayload)
                .build();
            
            SendMessageResponse response = sqsClient.sendMessage(request);
            log.info("Enqueued order {} to OrderQueue, messageId {}", orderId, response.messageId());

        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to build order message for order " + orderId, e);
        }
    }
    
}
