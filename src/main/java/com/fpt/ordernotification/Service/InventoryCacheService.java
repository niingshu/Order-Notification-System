package com.fpt.ordernotification.Service;

import java.util.UUID;

import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import com.fpt.ordernotification.Dto.ProductCacheDto;
import com.fpt.ordernotification.Exception.ResourceNotFoundException;
import com.fpt.ordernotification.Repository.ProductsRepository;

// Cache seam for product reads, a SEPARATE bean on purpose: @Cacheable only fires when a
// call crosses Spring's proxy, so a self-call inside OrderService would skip the cache.
@Service
public class InventoryCacheService {

    // No RedisTemplate here: @Cacheable delegates all Redis I/O to the CacheManager in
    // CacheConfig, so this repository is only ever reached on a cache miss.
    private final ProductsRepository productsRepository;

    public InventoryCacheService(ProductsRepository productsRepository) {
        this.productsRepository = productsRepository;
    }

    // Cache-aside: HIT -> Redis answers and this body never runs; MISS -> Postgres, cached
    // as products::<id> for 10 min. Throwing (not null) keeps "not found" out of the cache.
    @Cacheable(cacheNames = "products", key = "#productId")
    public ProductCacheDto getProduct(UUID productId) {
        return productsRepository.findById(productId)
                .map(product -> new ProductCacheDto(
                        product.getId(),
                        product.getName(),
                        product.getPrice()))
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Product not found with Id: " + productId));
    }
}
