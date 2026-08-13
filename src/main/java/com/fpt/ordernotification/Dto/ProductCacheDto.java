package com.fpt.ordernotification.Dto;

import java.math.BigDecimal;
import java.util.UUID;

// The cache shape stored in Redis under products::<id>, holding only what order pricing
// needs. A plain record, NOT the Products entity, whose Hibernate metadata serializes badly.
public record ProductCacheDto(
        UUID id,
        String name,
        BigDecimal price
) {}
