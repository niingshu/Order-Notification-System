// Infra setup: defines the single SqsClient bean shared by every producer.
// Region comes from aws.region, defaulting to ap-northeast-1.
package com.fpt.ordernotification.Config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sqs.SqsClient;

@Configuration
public class SqsConfig {

    @Value("${aws.region:ap-northeast-1}")
    private String region;

    @Bean
    public SqsClient sqsClient() {
        //.build() attaches DefaultCredentialsProvider, which resolves credentials from env
        //vars, system properties, or the ECS task role -- so no keys are ever held in code.
        return SqsClient.builder()
                .region(Region.of(region))
                .build();
    }
}