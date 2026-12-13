package org.fastfood.orders.application;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

import org.fastfood.orders.domain.CustomerOrder;

public record OrderSummary(UUID id, CustomerOrder.Status status, OffsetDateTime createdAt,
                           OffsetDateTime completedAt, BigDecimal totalAmount) {}
