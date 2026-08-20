// Infra setup: defines the single SnsClient bean shared by every publisher.
// Region comes from aws.region, defaulting to ap-northeast-1.
package com.fpt.ordernotification.Config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sns.SnsClient;

@Configuration
public class SnsConfig {

    @Value("${aws.region:ap-northeast-1}")
    private String region;

    @Bean
    public SnsClient snsClient() {
        //same provider chain as SqsConfig: ~/.aws on a laptop, the task role on ECS -- which
        //is where the sns:Publish grant on ecs-orderprocessor-task takes effect
        return SnsClient.builder()
                .region(Region.of(region))
                .build();
    }
}
