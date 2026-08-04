package com.fpt.ordernotification.Dto;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

// The API input shape: what a client sends to POST /orders.
// A record's components (in parentheses) ARE its fields — this is
// what the stub was missing.
public record RequestOrderDto(
        @NotNull UUID userId,          // -> orders.user_id (later: from the JWT instead)
        // List<@Valid Item> is what makes validation descend INTO each element.
        // @NotEmpty alone only checks the list itself, leaving Item's own
        // constraints unchecked no matter what the controller annotates.
        @NotEmpty List<@Valid Item> items  // line items -> order_items + total_amount
) {
    // One product + quantity. Each Item becomes a row in order_items.
    public record Item(
            @NotNull UUID productId,
            @Positive int quantity
    ) {}
}

