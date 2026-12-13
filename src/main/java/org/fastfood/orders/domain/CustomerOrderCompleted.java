package org.fastfood.orders.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record CustomerOrderCompleted(UUID orderId, Instant completedAt, BigDecimal totalAmount) {}
