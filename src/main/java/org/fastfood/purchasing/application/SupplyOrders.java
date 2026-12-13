package org.fastfood.purchasing.application;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.fastfood.purchasing.domain.SupplyOrder;

public interface SupplyOrders {
    void insert(SupplyOrder order);
    Optional<SupplyOrder> find(UUID id);
    Optional<SupplyOrder> lock(UUID id);
    List<Summary> summaries();
    void update(SupplyOrder before, SupplyOrder after);

    record Summary(UUID id, String supplier, SupplyOrder.Status status, OffsetDateTime createdAt) {}
}
