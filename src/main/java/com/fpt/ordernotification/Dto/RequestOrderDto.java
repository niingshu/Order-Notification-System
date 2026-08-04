package com.fpt.ordernotification.Dto;

import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;
import software.amazon.awssdk.annotations.NotNull;

// The API input shape: what a client sends to POST /orders.
// A record's components (in parentheses) ARE its fields — this is
// what the stub was missing.
public record RequestOrderDto(
        @NotNull UUID userId,          // -> orders.user_id (later: from the JWT instead)
        @NotEmpty List<Item> items      // line items -> order_items + total_amount
) {
    // One product + quantity. Each Item becomes a row in order_items.
    public record Item(
            @NotNull UUID productId,
            @Positive int quantity
    ) {}
}

