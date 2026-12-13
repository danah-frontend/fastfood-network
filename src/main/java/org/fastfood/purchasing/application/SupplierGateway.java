package org.fastfood.purchasing.application;

import org.fastfood.purchasing.domain.SupplyOrder;

public interface SupplierGateway {
    void send(SupplyOrder order);
}
