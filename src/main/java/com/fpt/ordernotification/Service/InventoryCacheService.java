package com.fpt.ordernotification.Service;

import java.util.UUID;

import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import com.fpt.ordernotification.Dto.ProductCacheDto;
import com.fpt.ordernotification.Exception.ResourceNotFoundException;
import com.fpt.ordernotification.Repository.ProductsRepository;

// Cache seam for product-catalog reads. This is a SEPARATE bean on purpose:
// @Cacheable only fires when a call crosses Spring's proxy, so OrderService has
// to call THIS bean. A self-call to a @Cacheable method inside OrderService
// would bypass the proxy and silently skip the cache entirely.
@Service
public class InventoryCacheService {

    // Note: no RedisTemplate here. With @Cacheable, Spring's CacheManager
    // (configured in CacheConfig) does all the Redis reading/writing/serialization.
    // This method only ever touches Postgres -- on a cache miss.
    private final ProductsRepository productsRepository;

    public InventoryCacheService(ProductsRepository productsRepository) {
        this.productsRepository = productsRepository;
    }

    // Cache-aside, handled for us by Spring:
    //   HIT  -> Redis answers, this method body never runs
    //   MISS -> body runs, hits Postgres, result is stored under key "products::<id>"
    //           as JSON with a 10-min TTL (see CacheConfig's defaults).
    // cacheNames = "products" links this to that cache config.
    // key = "#productId" -> the argument becomes the key -> "products::<uuid>".
    //
    // We throw on a missing product instead of returning null, so a "not found"
    // result is never cached (disableCachingNullValues in CacheConfig backs this up).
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
