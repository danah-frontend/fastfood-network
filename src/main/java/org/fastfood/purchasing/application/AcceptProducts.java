package org.fastfood.purchasing.application;

import java.util.Optional;
import java.util.UUID;

import org.fastfood.inventory.application.ReceiveStock;
import org.fastfood.inventory.application.StockReceipt;
import org.fastfood.purchasing.domain.SupplyOrder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AcceptProducts {
    private final SupplyOrders orders;
    private final ReceiveStock stock;

    AcceptProducts(SupplyOrders orders, ReceiveStock stock) {
        this.orders = orders;
        this.stock = stock;
    }

    @Transactional
    public Optional<SupplyOrder> accept(UUID id) {
        return orders.lock(id).map(order -> {
            if (order.status() == SupplyOrder.Status.ACCEPTED) {
                return order;
            }
            SupplyOrder accepted = order.accept();
            stock.receive(accepted.lines().stream()
                    .map(line -> new StockReceipt(line.id(), line.productCode(), line.quantity(), line.expiresOn()))
                    .toList());
            orders.update(order, accepted);
            return accepted;
        });
    }
}
