package org.fastfood.orders.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public record CustomerOrder(UUID id, Status status, List<OrderLine> lines) {
    public CustomerOrder {
        lines = List.copyOf(lines);
    }

    public static CustomerOrder draft(List<OrderItem> items) {
        return new CustomerOrder(UUID.randomUUID(), Status.DRAFT, items.stream().map(OrderLine::pending).toList());
    }

    public CustomerOrder addItem(OrderItem item) {
        requireStatus(Status.DRAFT, "Состав можно менять только в черновике");
        var updated = new ArrayList<>(lines);
        updated.add(OrderLine.pending(item));
        return new CustomerOrder(id, status, updated);
    }

    public CustomerOrder changeQuantity(UUID lineId, int quantity) {
        requireStatus(Status.DRAFT, "Состав можно менять только в черновике");
        int index = lineIndex(lineId);
        var updated = new ArrayList<>(lines);
        updated.set(index, updated.get(index).withQuantity(quantity));
        return new CustomerOrder(id, status, updated);
    }

    public CustomerOrder removeItem(UUID lineId) {
        requireStatus(Status.DRAFT, "Состав можно менять только в черновике");
        var updated = new ArrayList<>(lines);
        updated.remove(lineIndex(lineId));
        return new CustomerOrder(id, status, updated);
    }

    public CustomerOrder place() {
        requireStatus(Status.DRAFT, "На кухню можно отправить только черновик");
        if (lines.isEmpty()) {
            throw new OrderRejected("Добавьте хотя бы одну позицию перед отправкой на кухню");
        }
        return new CustomerOrder(id, Status.PLACED, lines);
    }

    public CustomerOrder startCooking() {
        requireStatus(Status.PLACED, "Начать приготовление можно после передачи на кухню");
        return new CustomerOrder(id, Status.COOKING, lines);
    }

    public CustomerOrder markReady(UUID lineId) {
        requireStatus(Status.COOKING, "Готовность позиций отмечают во время приготовления");
        int index = lineIndex(lineId);
        var updated = new ArrayList<>(lines);
        OrderLine line = updated.get(index);
        if (line.ready()) {
            throw new OrderRejected("Эта позиция уже готова");
        }
        updated.set(index, line.markReady());
        Status nextStatus = updated.stream().allMatch(OrderLine::ready) ? Status.READY : Status.COOKING;
        return new CustomerOrder(id, nextStatus, updated);
    }

    public CustomerOrder complete() {
        requireStatus(Status.READY, "Выдать можно только полностью готовый заказ");
        return new CustomerOrder(id, Status.COMPLETED, lines);
    }

    public CustomerOrder cancel() {
        if (status != Status.DRAFT && status != Status.PLACED) {
            throw new OrderRejected("Отмена доступна только до начала приготовления");
        }
        return new CustomerOrder(id, Status.CANCELLED, lines);
    }

    public BigDecimal totalAmount() {
        return lines.stream()
                .map(OrderLine::item)
                .map(item -> item.unitPrice().multiply(BigDecimal.valueOf(item.quantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private int lineIndex(UUID lineId) {
        for (int index = 0; index < lines.size(); index++) {
            if (lines.get(index).id().equals(lineId)) {
                return index;
            }
        }
        throw new OrderRejected("Позиция не найдена в этом заказе");
    }

    private void requireStatus(Status required, String message) {
        if (status != required) {
            throw new OrderRejected(message);
        }
    }

    public enum Status {
        DRAFT,
        PLACED,
        COOKING,
        READY,
        COMPLETED,
        CANCELLED
    }

    public static final class OrderRejected extends IllegalStateException {
        private OrderRejected(String message) {
            super(message);
        }
    }
}
