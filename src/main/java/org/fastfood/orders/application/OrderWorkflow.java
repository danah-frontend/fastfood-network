package org.fastfood.orders.application;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;

import org.fastfood.orders.domain.CustomerOrder;
import org.fastfood.orders.domain.CustomerOrderCompleted;
import org.fastfood.orders.domain.OrderItem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class OrderWorkflow {
    private final CustomerOrderRepository orders;

    public OrderWorkflow(CustomerOrderRepository orders) {
        this.orders = orders;
    }

    public Optional<CustomerOrder> addItem(UUID orderId, OrderItem item) {
        return change(orderId, order -> order.addItem(item));
    }

    public Optional<CustomerOrder> changeQuantity(UUID orderId, UUID lineId, int quantity) {
        return change(orderId, order -> order.changeQuantity(lineId, quantity));
    }

    public Optional<CustomerOrder> removeItem(UUID orderId, UUID lineId) {
        return change(orderId, order -> order.removeItem(lineId));
    }

    public Optional<CustomerOrder> startCooking(UUID orderId) {
        return change(orderId, CustomerOrder::startCooking);
    }

    public Optional<CustomerOrder> markReady(UUID orderId, UUID lineId) {
        return change(orderId, order -> order.markReady(lineId));
    }

    public Optional<CustomerOrder> complete(UUID orderId) {
        return change(orderId, CustomerOrder::complete).map(order -> {
            orders.recordCompletion(new CustomerOrderCompleted(order.id(), Instant.now(), order.totalAmount()));
            return order;
        });
    }

    public Optional<CustomerOrder> cancel(UUID orderId) {
        return change(orderId, CustomerOrder::cancel);
    }

    private Optional<CustomerOrder> change(UUID orderId, UnaryOperator<CustomerOrder> operation) {
        return orders.findByIdForUpdate(orderId).map(current -> {
            CustomerOrder changed = operation.apply(current);
            if (!changed.lines().equals(current.lines())) {
                orders.replaceLines(changed);
            }
            if (changed.status() != current.status()) {
                orders.updateStatus(changed);
            }
            return changed;
        });
    }
}
