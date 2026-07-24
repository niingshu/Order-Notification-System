package com.fpt.ordernotification.Dto;

import java.math.BigDecimal;
import java.util.UUID;

// The cache shape: what gets stored in Redis under products::<id>.
// A plain record, NOT the Products JPA entity -- entities carry Hibernate
// proxies/metadata that do not serialize to JSON cleanly.
// Only the fields order pricing/existence checks actually need.
public record ProductCacheDto(
        UUID id,
        String name,
        BigDecimal price
) {}
