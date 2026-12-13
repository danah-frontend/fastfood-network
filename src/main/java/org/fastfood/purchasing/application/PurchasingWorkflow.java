package org.fastfood.purchasing.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;

import org.fastfood.inventory.application.InventoryCatalog;
import org.fastfood.purchasing.domain.SupplyLine;
import org.fastfood.purchasing.domain.SupplyOrder;
import org.fastfood.shared.RestaurantCalendar;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class PurchasingWorkflow {
    private final SupplyOrders orders;
    private final InventoryCatalog catalog;
    private final SupplierGateway supplier;
    private final RestaurantCalendar calendar;

    PurchasingWorkflow(SupplyOrders orders, InventoryCatalog catalog, SupplierGateway supplier,
                       RestaurantCalendar calendar) {
        this.orders = orders;
        this.catalog = catalog;
        this.supplier = supplier;
        this.calendar = calendar;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Optional<SupplyOrder> find(UUID id) {
        return orders.find(id);
    }

    @Transactional(readOnly = true)
    public List<SupplyOrders.Summary> summaries() {
        return orders.summaries();
    }

    public SupplyOrder createDraft(String supplier, String productCode, BigDecimal quantity) {
        List<SupplyLine> lines = productCode == null || productCode.isBlank()
                ? List.of() : List.of(line(productCode, quantity));
        SupplyOrder draft = SupplyOrder.draft(supplier, lines);
        orders.insert(draft);
        return draft;
    }

    public Optional<SupplyOrder> addLine(UUID id, String productCode, BigDecimal quantity) {
        return change(id, order -> order.addLine(line(productCode, quantity)));
    }

    public Optional<SupplyOrder> send(UUID id) {
        return change(id, order -> {
            SupplyOrder sent = order.send();
            supplier.send(sent);
            return sent;
        });
    }

    public Optional<SupplyOrder> confirmBySupplier(UUID id) {
        return change(id, SupplyOrder::confirmBySupplier);
    }

    public Optional<SupplyOrder> rejectBySupplier(UUID id) {
        return change(id, SupplyOrder::rejectBySupplier);
    }

    public Optional<SupplyOrder> dispatch(UUID id) {
        return change(id, SupplyOrder::dispatch);
    }

    public Optional<SupplyOrder> arrive(UUID id) {
        return change(id, SupplyOrder::arrive);
    }

    public Optional<SupplyOrder> inspect(UUID id, boolean passed, Map<UUID, LocalDate> expiries) {
        return change(id, order -> order.inspect(passed, expiries, calendar.today()));
    }

    public Optional<SupplyOrder> requestReturn(UUID id) {
        return change(id, SupplyOrder::requestReturn);
    }

    public Optional<SupplyOrder> confirmReturn(UUID id) {
        return change(id, SupplyOrder::confirmReturn);
    }

    private SupplyLine line(String productCode, BigDecimal quantity) {
        return SupplyLine.ordered(catalog.product(productCode).code(), quantity);
    }

    private Optional<SupplyOrder> change(UUID id, UnaryOperator<SupplyOrder> operation) {
        return orders.lock(id).map(before -> {
            SupplyOrder after = operation.apply(before);
            if (!after.equals(before)) {
                orders.update(before, after);
            }
            return after;
        });
    }
}
