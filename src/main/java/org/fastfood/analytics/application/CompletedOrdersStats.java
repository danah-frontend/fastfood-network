package org.fastfood.analytics.application;

import java.math.BigDecimal;

public record CompletedOrdersStats(long orderCount, BigDecimal totalAmount) {}
