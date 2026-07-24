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
    @NotNull UUID id,
    @NotNull UUID userId,
    @NotNull String status,
    @NotNull BigDecimal totalAmount,
    OffsetDateTime createdAt,
    @NotEmpty List<Item> items
) {
    //reads from the row in order_items
    public record Item(
            @NotNull UUID productId,
            @Positive int quantity,
            BigDecimal unitPrice
    ) {}
}
