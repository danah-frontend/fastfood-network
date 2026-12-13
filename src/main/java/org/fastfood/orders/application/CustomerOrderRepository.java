package org.fastfood.orders.application;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.fastfood.orders.domain.CustomerOrder;
import org.fastfood.orders.domain.CustomerOrderCompleted;

public interface CustomerOrderRepository {
    void insert(CustomerOrder order);

    Optional<CustomerOrder> findByIdForUpdate(UUID id);

    Optional<CustomerOrder> findById(UUID id);

    List<OrderSummary> findSummaries();

    void updateStatus(CustomerOrder order);

    void replaceLines(CustomerOrder order);

    void recordCompletion(CustomerOrderCompleted completion);
}
