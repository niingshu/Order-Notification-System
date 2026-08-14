package com.fpt.ordernotification.Dto;

import java.util.UUID;

// The OrderQueue message contract. Only the id travels: the worker re-reads
// everything else from Postgres, so a message can never carry stale state.
public record OrderMessageDto(UUID orderId) {}
