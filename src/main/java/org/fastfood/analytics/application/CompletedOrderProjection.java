package org.fastfood.analytics.application;

import java.util.List;

import org.fastfood.orders.domain.CustomerOrderCompleted;

public interface CompletedOrderProjection {
    void append(List<CustomerOrderCompleted> completions);
}
