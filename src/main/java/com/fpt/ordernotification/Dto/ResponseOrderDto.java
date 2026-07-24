package com.fpt.ordernotification.Dto;

import java.util.List;
import java.util.UUID;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;
import software.amazon.awssdk.annotations.NotNull;

//api out shape: what the client gets back for an order
public record ResponseOrderDto (
    UUID id,
    UUID userId,
    String status,
    BigDecimal totalAmount,
    OffsetDateTime createdAt,
    List<Item> items
) {
    //reads from the row in order_items
    public record Item(
            UUID productId,
            int quantity,
            BigDecimal unitPrice
    ) {}
}
