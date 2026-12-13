package org.fastfood.inventory.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.fastfood.inventory.domain.InventoryPolicy.BalanceChange;
import org.fastfood.inventory.domain.InventoryProduct;
import org.fastfood.inventory.domain.StockBatch;

public interface InventoryRepository {
    List<ProductBalance> balances(LocalDate today);
    List<ExpiredBatch> batchesToWriteOff(LocalDate today);
    Optional<InventoryProduct> product(String code);
    Optional<InventoryProduct> lockProduct(String code);
    List<StockBatch> batches(String code);
    boolean received(UUID sourceLineId);
    boolean insertBatch(UUID batchId, StockReceipt receipt);
    void updateBatch(BalanceChange change);
    void recordMovement(UUID batchId, MovementKind kind, BigDecimal delta);
    void updateProduct(String code, boolean critical, boolean stockChanged);
    void recordCriticalLevel(String code, BigDecimal available);
    void insertStocktake(UUID id, InventoryProduct product, Map<UUID, BigDecimal> counts);
    Optional<Stocktake> lockStocktake(UUID id);
    void markStocktakeApplied(UUID id);
    List<StocktakeSummary> stocktakes(String code);
    List<StocktakeDifference> stocktakeDifferences(String code);
    List<Movement> recentMovements(String code);

    enum MovementKind { RECEIVED, CONSUMED, EXPIRED, ADJUSTED }

    record ExpiredBatch(UUID id, String productCode, String productName, LocalDate expiresOn, BigDecimal quantity) {}
    record Stocktake(UUID id, String productCode, long revision, boolean applied, Map<UUID, BigDecimal> counts) {}
    record StocktakeSummary(UUID id, OffsetDateTime takenAt, OffsetDateTime appliedAt, long revision) {}
    record StocktakeDifference(UUID stocktakeId, UUID batchId, BigDecimal expected, BigDecimal counted) {}
    record Movement(UUID batchId, MovementKind kind, BigDecimal delta, OffsetDateTime recordedAt) {}
}
