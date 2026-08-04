package com.fpt.ordernotification.Dto;

import java.time.OffsetDateTime;
import java.util.UUID;

// The narrow read shape for GET /orders/{id}/status.
// Deliberately NOT ResponseOrderDto: a status check should not ship every
// line item and unit price, and keeping the two apart stops /status from
// becoming a duplicate of GET /orders/{id}.
//
// updatedAt is the field polling clients actually need -- it separates
// "still PENDING, checked a second ago" from "still PENDING, stuck for an hour".
// orders.updated_at is kept accurate by the trg_orders_updated_at trigger.
public record OrderStatusDto(
        UUID orderId,
        String status,
        OffsetDateTime updatedAt
) {}
