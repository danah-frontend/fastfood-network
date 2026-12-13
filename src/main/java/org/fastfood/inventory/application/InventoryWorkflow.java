package org.fastfood.inventory.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.fastfood.inventory.application.InventoryRepository.Movement;
import org.fastfood.inventory.application.InventoryRepository.MovementKind;
import org.fastfood.inventory.application.InventoryRepository.StocktakeDifference;
import org.fastfood.inventory.application.InventoryRepository.StocktakeSummary;
import org.fastfood.inventory.domain.InventoryPolicy;
import org.fastfood.inventory.domain.InventoryPolicy.BalanceChange;
import org.fastfood.inventory.domain.InventoryProduct;
import org.fastfood.inventory.domain.StockBatch;
import org.fastfood.inventory.domain.StockRejected;
import org.fastfood.shared.Quantity;
import org.fastfood.shared.RestaurantCalendar;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class InventoryWorkflow {
    private final InventoryRepository inventory;
    private final InventoryCatalog catalog;
    private final InventoryBalances balances;
    private final RestaurantCalendar calendar;

    InventoryWorkflow(InventoryRepository inventory, InventoryCatalog catalog, InventoryBalances balances,
                      RestaurantCalendar calendar) {
        this.inventory = inventory;
        this.catalog = catalog;
        this.balances = balances;
        this.calendar = calendar;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ProductDetail detail(String code) {
        var product = catalog.product(code);
        LocalDate date = calendar.today();
        List<StockBatch> batches = inventory.batches(code);
        return new ProductDetail(new ProductBalance(product, InventoryPolicy.available(batches, date)), date, batches,
                inventory.stocktakes(code), inventory.stocktakeDifferences(code).stream()
                .collect(Collectors.groupingBy(StocktakeDifference::stocktakeId)), inventory.recentMovements(code));
    }

    public void consume(String code, BigDecimal amount) {
        InventoryProduct product = balances.lockProduct(code);
        LocalDate date = calendar.today();
        var changes = InventoryPolicy.consume(inventory.batches(code), amount, date);
        applyChanges(product, date, changes, MovementKind.CONSUMED);
    }

    public int writeOffExpired() {
        LocalDate date = calendar.today();
        int writtenOff = 0;
        for (ProductBalance balance : inventory.balances(date)) {
            InventoryProduct product = balances.lockProduct(balance.product().code());
            var changes = inventory.batches(product.code()).stream()
                    .filter(batch -> !batch.usableOn(date) && batch.quantity().signum() > 0)
                    .map(batch -> new BalanceChange(batch, BigDecimal.ZERO))
                    .toList();
            applyChanges(product, date, changes, MovementKind.EXPIRED);
            writtenOff += changes.size();
        }
        return writtenOff;
    }

    public UUID takeStock(String code, long revision, Map<UUID, BigDecimal> counts) {
        InventoryProduct product = balances.lockProduct(code);
        if (product.revision() != revision) {
            throw new StockRejected("Остатки изменились. Обновите страницу и повторите подсчёт.");
        }
        var eligible = eligibleBatches(code, calendar.today());
        requireMatchingBatches(eligible, counts.keySet());
        var normalized = counts.entrySet().stream().collect(Collectors.toMap(
                Map.Entry::getKey, entry -> Quantity.nonNegative(entry.getValue())));
        UUID id = UUID.randomUUID();
        inventory.insertStocktake(id, product, normalized);
        return id;
    }

    public void adjustStock(String code, UUID stocktakeId) {
        var stocktake = inventory.lockStocktake(stocktakeId)
                .filter(count -> Objects.equals(count.productCode(), code))
                .orElseThrow(() -> new StockRejected("Подсчёт для этого продукта не найден."));
        InventoryProduct product = balances.lockProduct(code);
        if (stocktake.applied()) {
            throw new StockRejected("Этот подсчёт уже применён.");
        }
        if (product.revision() != stocktake.revision()) {
            throw new StockRejected("После подсчёта были движения. Выполните новый подсчёт.");
        }
        LocalDate date = calendar.today();
        var eligible = eligibleBatches(code, date);
        requireMatchingBatches(eligible, stocktake.counts().keySet());
        var changes = eligible.stream()
                .map(batch -> new BalanceChange(batch, stocktake.counts().get(batch.id())))
                .filter(change -> change.delta().signum() != 0)
                .toList();
        applyChanges(product, date, changes, MovementKind.ADJUSTED);
        inventory.markStocktakeApplied(stocktakeId);
    }

    private List<StockBatch> eligibleBatches(String code, LocalDate date) {
        return inventory.batches(code).stream().filter(batch -> batch.usableOn(date)).toList();
    }

    private void requireMatchingBatches(List<StockBatch> eligible, Set<UUID> counted) {
        var expected = eligible.stream().map(StockBatch::id).collect(Collectors.toSet());
        if (expected.isEmpty() || !expected.equals(counted)) {
            throw new StockRejected("Подсчёт должен охватывать все текущие пригодные партии продукта.");
        }
    }

    private void applyChanges(InventoryProduct product, LocalDate date, List<BalanceChange> changes,
                              MovementKind kind) {
        for (BalanceChange change : changes) {
            inventory.updateBatch(change);
            inventory.recordMovement(change.batch().id(), kind, change.delta());
        }
        balances.refresh(product, date, !changes.isEmpty());
    }

    public record ProductDetail(ProductBalance balance, LocalDate date, List<StockBatch> batches,
                                List<StocktakeSummary> stocktakes, Map<UUID, List<StocktakeDifference>> differences,
                                List<Movement> movements) {}
}
