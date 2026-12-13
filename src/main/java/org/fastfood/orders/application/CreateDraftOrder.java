package org.fastfood.orders.application;

import java.util.List;

import org.fastfood.orders.domain.CustomerOrder;
import org.fastfood.orders.domain.OrderItem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CreateDraftOrder {
    private final CustomerOrderRepository orders;

    public CreateDraftOrder(CustomerOrderRepository orders) {
        this.orders = orders;
    }

    @Transactional
    public CustomerOrder create(List<OrderItem> items) {
        CustomerOrder draft = CustomerOrder.draft(items);
        orders.insert(draft);
        return draft;
    }
}
