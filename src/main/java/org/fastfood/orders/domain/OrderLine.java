package org.fastfood.orders.domain;

import java.util.UUID;

public record OrderLine(UUID id, OrderItem item, boolean ready) {
    public static OrderLine pending(OrderItem item) {
        return new OrderLine(UUID.randomUUID(), item, false);
    }

    OrderLine withQuantity(int quantity) {
        return new OrderLine(id, new OrderItem(item.name(), quantity, item.unitPrice()), ready);
    }

    OrderLine markReady() {
        return new OrderLine(id, item, true);
    }
}
