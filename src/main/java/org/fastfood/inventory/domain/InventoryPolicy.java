package org.fastfood.inventory.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.fastfood.shared.Quantity;

public final class InventoryPolicy {
    private InventoryPolicy() {}

    public static BigDecimal available(List<StockBatch> batches, LocalDate date) {
        return batches.stream().filter(batch -> batch.usableOn(date))
                .map(StockBatch::quantity).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public static List<BalanceChange> consume(List<StockBatch> batches, BigDecimal quantity, LocalDate date) {
        BigDecimal remaining = Quantity.positive(quantity);
        var usable = batches.stream()
                .filter(batch -> batch.usableOn(date) && batch.quantity().signum() > 0)
                .sorted(Comparator.comparing(StockBatch::expiresOn).thenComparing(StockBatch::id))
                .toList();
        if (usable.stream().map(StockBatch::quantity).reduce(BigDecimal.ZERO, BigDecimal::add)
                .compareTo(remaining) < 0) {
            throw new StockRejected("Недостаточно пригодного запаса для расхода.");
        }
        var changes = new ArrayList<BalanceChange>();
        for (StockBatch batch : usable) {
            BigDecimal consumed = remaining.min(batch.quantity());
            changes.add(new BalanceChange(batch, batch.quantity().subtract(consumed)));
            remaining = remaining.subtract(consumed);
            if (remaining.signum() == 0) {
                break;
            }
        }
        return changes;
    }

    public record BalanceChange(StockBatch batch, BigDecimal quantity) {
        public BigDecimal delta() {
            return quantity.subtract(batch.quantity());
        }
    }
}
