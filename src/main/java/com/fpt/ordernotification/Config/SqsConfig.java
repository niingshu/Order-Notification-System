// this is where we configure the SqsClient bean -- infra setup
//create the configureation bean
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
        //automatically uses DefaultCredentialsProvider, it finds credentials <- this is generated in .build()
        return SqsClient.builder() 
                .region(Region.of(region))
                //via env variables, system properties, or IAM roles.
                .build();
    }
}