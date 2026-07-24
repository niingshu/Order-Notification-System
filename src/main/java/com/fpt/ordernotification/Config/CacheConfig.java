//this is where we set up the standard JSON serialization so Redis data remains human-readable 
package com.fpt.ordernotification.Config;

import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.StringRedisSerializer;

import java.time.Duration; //TTL

@Configuration //spring processes this class to create beans
@EnableCaching //activates cache manager
public class CacheConfig {
    
    @Bean
    public RedisCacheManager cacheManager(RedisConnectionFactory connectionFactory) { //auto-injected by spirng based on application.properties
        //configure the JSON serialization for values and Spring serialization for keys
        RedisCacheConfiguration config = RedisCacheConfiguration.defaultCacheConfig()
            .entryTtl(Duration.ofMinutes(10)) //Default TTL cached keys every 10min
            .disableCachingNullValues()
            .serializeKeysWith(
                RedisSerializationContext.SerializationPair.fromSerializer(new StringRedisSerializer())
            )
            .serializeValuesWith(
                RedisSerializationContext.SerializationPair.fromSerializer(new GenericJackson2JsonRedisSerializer()) //converts java objects to json strings before storing in Redis
            ); 
        
        return RedisCacheManager.builder(connectionFactory)
            .cacheDefaults(config)
            .build();
        
    }
}
