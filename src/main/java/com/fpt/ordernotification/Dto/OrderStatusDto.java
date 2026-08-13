package com.fpt.ordernotification.Dto;

import java.time.OffsetDateTime;
import java.util.UUID;

// The narrow read shape for GET /orders/{id}/status -- deliberately NOT ResponseOrderDto,
// so a status poll ships no line items and /status never duplicates GET /orders/{id}.
public record OrderStatusDto(
        UUID orderId,
        String status,
        //what polling clients actually need: separates "PENDING, checked a second ago"
        //from "PENDING, stuck for an hour". Kept accurate by the trg_orders_updated_at trigger.
        OffsetDateTime updatedAt
) {}
