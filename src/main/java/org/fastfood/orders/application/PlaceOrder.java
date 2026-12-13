package org.fastfood.orders.application;

import java.util.Optional;
import java.util.UUID;

import org.fastfood.orders.domain.CustomerOrder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PlaceOrder {
    private final CustomerOrderRepository orders;

    public PlaceOrder(CustomerOrderRepository orders) {
        this.orders = orders;
    }

    @Transactional
    public Optional<CustomerOrder> place(UUID id) {
        return orders.findByIdForUpdate(id).map(order -> {
            CustomerOrder placedOrder = order.place();
            orders.update(order, placedOrder);
            return placedOrder;
        });
    }
}
