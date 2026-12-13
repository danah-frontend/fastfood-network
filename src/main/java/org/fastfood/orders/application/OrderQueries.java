package org.fastfood.orders.application;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.fastfood.orders.domain.CustomerOrder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderQueries {
    private final CustomerOrderRepository orders;

    public OrderQueries(CustomerOrderRepository orders) {
        this.orders = orders;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Optional<CustomerOrder> find(UUID id) {
        return orders.findById(id);
    }

    @Transactional(readOnly = true)
    public List<OrderSummary> summaries() {
        return orders.findSummaries();
    }
}
