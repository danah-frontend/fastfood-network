package org.fastfood.inventory.infrastructure;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.fastfood.inventory.application.InventoryRepository;
import org.fastfood.inventory.application.ProductBalance;
import org.fastfood.inventory.application.StockReceipt;
import org.fastfood.inventory.domain.InventoryPolicy.BalanceChange;
import org.fastfood.inventory.domain.InventoryProduct;
import org.fastfood.inventory.domain.StockBatch;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcInventoryRepository implements InventoryRepository {
    private final JdbcClient jdbc;

    JdbcInventoryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<ProductBalance> balances(LocalDate today) {
        return jdbc.sql("""
                SELECT p.*, coalesce(sum(b.quantity), 0) AS available
                FROM inventory_products p
                LEFT JOIN inventory_batches b ON b.product_code = p.code AND b.expires_on >= :today
                GROUP BY p.code
                ORDER BY p.code
                """).param("today", today)
                .query((row, index) -> new ProductBalance(productRow(row), row.getBigDecimal("available"))).list();
    }

    @Override
    public List<ExpiredBatch> batchesToWriteOff(LocalDate today) {
        return jdbc.sql("""
                SELECT b.id, b.product_code, p.name, b.expires_on, b.quantity
                FROM inventory_batches b
                JOIN inventory_products p ON p.code = b.product_code
                WHERE b.expires_on < :today AND b.quantity > 0
                ORDER BY b.expires_on, b.product_code, b.id
                """).param("today", today)
                .query((row, index) -> new ExpiredBatch(row.getObject("id", UUID.class),
                        row.getString("product_code"), row.getString("name"),
                        row.getObject("expires_on", LocalDate.class), row.getBigDecimal("quantity"))).list();
    }

    @Override
    public Optional<InventoryProduct> product(String code) {
        return jdbc.sql("SELECT * FROM inventory_products WHERE code = :code").param("code", code)
                .query((row, index) -> productRow(row)).optional();
    }

    @Override
    public Optional<InventoryProduct> lockProduct(String code) {
        return jdbc.sql("SELECT * FROM inventory_products WHERE code = :code FOR UPDATE").param("code", code)
                .query((row, index) -> productRow(row)).optional();
    }

    private InventoryProduct productRow(ResultSet row) throws SQLException {
        return new InventoryProduct(row.getString("code"), row.getString("name"), row.getBigDecimal("reorder_point"),
                row.getLong("revision"), row.getBoolean("critical"));
    }

    @Override
    public List<StockBatch> batches(String code) {
        return jdbc.sql("""
                SELECT id, expires_on, quantity FROM inventory_batches
                WHERE product_code = :code ORDER BY expires_on, id
                """).param("code", code)
                .query((row, index) -> new StockBatch(row.getObject("id", UUID.class), code,
                        row.getObject("expires_on", LocalDate.class), row.getBigDecimal("quantity"))).list();
    }

    @Override
    public boolean received(UUID sourceLineId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM inventory_batches WHERE source_line_id = :id)")
                .param("id", sourceLineId).query(Boolean.class).single();
    }

    @Override
    public boolean insertBatch(UUID batchId, StockReceipt receipt) {
        return jdbc.sql("""
                INSERT INTO inventory_batches (id, source_line_id, product_code, expires_on, quantity)
                VALUES (:id, :lineId, :code, :expiry, :quantity)
                ON CONFLICT (source_line_id) DO NOTHING
                """).param("id", batchId).param("lineId", receipt.sourceLineId())
                .param("code", receipt.productCode()).param("expiry", receipt.expiresOn())
                .param("quantity", receipt.quantity()).update() == 1;
    }

    @Override
    public void updateBatch(BalanceChange change) {
        jdbc.sql("UPDATE inventory_batches SET quantity = :quantity WHERE id = :id")
                .param("quantity", change.quantity()).param("id", change.batch().id()).update();
    }

    @Override
    public void recordMovement(UUID batchId, MovementKind kind, BigDecimal delta) {
        jdbc.sql("INSERT INTO inventory_movements (batch_id, kind, quantity_delta) VALUES (:id, :kind, :delta)")
                .param("id", batchId).param("kind", kind.name()).param("delta", delta).update();
    }

    @Override
    public void updateProduct(String code, boolean critical, boolean stockChanged) {
        jdbc.sql("""
                UPDATE inventory_products SET critical = :critical, revision = revision + :increment WHERE code = :code
                """).param("critical", critical).param("increment", stockChanged ? 1 : 0).param("code", code).update();
    }

    @Override
    public void recordCriticalLevel(String code, BigDecimal available) {
        jdbc.sql("INSERT INTO inventory_critical_stock_events (product_code, available_quantity) VALUES (:code, :available)")
                .param("code", code).param("available", available).update();
    }

    @Override
    public void insertStocktake(UUID id, InventoryProduct product, Map<UUID, BigDecimal> counts) {
        jdbc.sql("INSERT INTO inventory_stocktakes (id, product_code, stock_revision) VALUES (:id, :code, :revision)")
                .param("id", id).param("code", product.code()).param("revision", product.revision()).update();
        for (var entry : counts.entrySet()) {
            jdbc.sql("""
                    INSERT INTO inventory_stocktake_lines (stocktake_id, batch_id, counted_quantity, expected_quantity)
                    SELECT :id, id, :quantity, quantity FROM inventory_batches WHERE id = :batch
                    """).param("id", id).param("batch", entry.getKey()).param("quantity", entry.getValue()).update();
        }
    }

    @Override
    public Optional<Stocktake> lockStocktake(UUID id) {
        return jdbc.sql("""
                SELECT product_code, stock_revision, applied_at IS NOT NULL AS applied
                FROM inventory_stocktakes WHERE id = :id FOR UPDATE
                """).param("id", id)
                .query((row, index) -> new Stocktake(id, row.getString("product_code"),
                        row.getLong("stock_revision"), row.getBoolean("applied"), Map.of()))
                .optional()
                .map(header -> new Stocktake(id, header.productCode(), header.revision(), header.applied(), counts(id)));
    }

    private Map<UUID, BigDecimal> counts(UUID id) {
        return jdbc.sql("SELECT batch_id, counted_quantity FROM inventory_stocktake_lines WHERE stocktake_id = :id")
                .param("id", id).query(rows -> {
                    Map<UUID, BigDecimal> counts = new HashMap<>();
                    while (rows.next()) {
                        counts.put(rows.getObject("batch_id", UUID.class), rows.getBigDecimal("counted_quantity"));
                    }
                    return Map.copyOf(counts);
                });
    }

    @Override
    public void markStocktakeApplied(UUID id) {
        jdbc.sql("UPDATE inventory_stocktakes SET applied_at = now() WHERE id = :id").param("id", id).update();
    }

    @Override
    public List<StocktakeSummary> stocktakes(String code) {
        return jdbc.sql("""
                SELECT id, taken_at, applied_at, stock_revision
                FROM inventory_stocktakes WHERE product_code = :code ORDER BY taken_at DESC, id
                """).param("code", code).query((row, index) -> new StocktakeSummary(row.getObject("id", UUID.class),
                row.getObject("taken_at", OffsetDateTime.class), row.getObject("applied_at", OffsetDateTime.class),
                row.getLong("stock_revision"))).list();
    }

    @Override
    public List<StocktakeDifference> stocktakeDifferences(String code) {
        return jdbc.sql("""
                SELECT s.id, l.batch_id, l.expected_quantity, l.counted_quantity
                FROM inventory_stocktake_lines l JOIN inventory_stocktakes s ON s.id = l.stocktake_id
                WHERE s.product_code = :code AND l.expected_quantity <> l.counted_quantity
                ORDER BY l.batch_id
                """).param("code", code).query((row, index) -> new StocktakeDifference(row.getObject("id", UUID.class),
                row.getObject("batch_id", UUID.class), row.getBigDecimal("expected_quantity"),
                row.getBigDecimal("counted_quantity"))).list();
    }

    @Override
    public List<Movement> recentMovements(String code) {
        return jdbc.sql("""
                SELECT m.batch_id, m.kind, m.quantity_delta, m.recorded_at
                FROM inventory_movements m JOIN inventory_batches b ON b.id = m.batch_id
                WHERE b.product_code = :code ORDER BY m.id DESC LIMIT 50
                """).param("code", code).query((row, index) -> new Movement(row.getObject("batch_id", UUID.class),
                MovementKind.valueOf(row.getString("kind")), row.getBigDecimal("quantity_delta"),
                row.getObject("recorded_at", OffsetDateTime.class))).list();
    }
}
