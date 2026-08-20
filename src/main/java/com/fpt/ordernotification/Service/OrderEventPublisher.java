package com.fpt.ordernotification.Service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.MessageAttributeValue;
import software.amazon.awssdk.services.sns.model.PublishRequest;
import software.amazon.awssdk.services.sns.model.PublishResponse;

import java.util.Map;
import java.util.UUID;

@Service
public class OrderEventPublisher {
    //the only record that an event actually went out -- nothing else logs the publish
    private static final Logger log = LoggerFactory.getLogger(OrderEventPublisher.class);

    private final SnsClient snsClient;
    private final String topicArn;
    private final ObjectMapper objectMapper; //Jackson serializer

    public OrderEventPublisher(SnsClient snsClient, @Value("${aws.sns.order-events-topic-arn}") String topicArn) {
        this.snsClient = snsClient;
        this.topicArn = topicArn;
        this.objectMapper = new ObjectMapper();
    }

    //status is the order's persisted status, never "what we hoped happened", so the event
    //cannot claim an outcome the database disagrees with
    public void publish(UUID orderId, String status) {
        try {
            //both keys are mandatory: PushSender indexes body["orderId"] and body["status"]
            //directly, so a missing one is a KeyError, not a blank field
            String jsonPayload = objectMapper.writeValueAsString(Map.of(
                    "orderId", orderId.toString(),
                    "status", status
            ));

            //subscribers can filter on attributes but never on the body, so the event type
            //has to travel here as well as inside the JSON
            Map<String, MessageAttributeValue> attributes = Map.of(
                    "eventType", MessageAttributeValue.builder()
                            .dataType("String")
                            .stringValue("ORDER_" + status)
                            .build()
            );

            PublishRequest request = PublishRequest.builder()
                    .topicArn(topicArn)
                    .message(jsonPayload)
                    .messageAttributes(attributes)
                    .build();

            PublishResponse response = snsClient.publish(request);
            log.info("Published ORDER_{} for order {} to OrderEvents, messageId {}",
                    status, orderId, response.messageId());

        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to build order event for order " + orderId, e);
        }
    }
}
