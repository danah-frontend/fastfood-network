package org.fastfood.purchasing.domain;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record SupplyOrder(UUID id, String supplier, Status status, Boolean inspectionPassed,
                          List<SupplyLine> lines) {
    public SupplyOrder {
        lines = List.copyOf(lines);
    }

    public static SupplyOrder draft(String supplier, List<SupplyLine> lines) {
        if (supplier == null || supplier.isBlank() || supplier.length() > 120 || supplier.indexOf(0) >= 0) {
            throw new IllegalArgumentException("Укажите поставщика. Название должно занимать до 120 символов.");
        }
        return new SupplyOrder(UUID.randomUUID(), supplier.strip(), Status.DRAFT, null, lines);
    }

    public SupplyOrder addLine(SupplyLine line) {
        require(Status.DRAFT, "Строки можно добавлять только в черновик.");
        var updated = new ArrayList<>(lines);
        updated.add(line);
        return new SupplyOrder(id, supplier, status, inspectionPassed, updated);
    }

    public SupplyOrder send() {
        require(Status.DRAFT, "Поставщику можно отправить только черновик.");
        if (lines.isEmpty()) {
            throw new Rejected("Добавьте хотя бы одну строку заказа.");
        }
        return withStatus(Status.SENT);
    }

    public SupplyOrder confirmBySupplier() {
        return recordSupplierResponse(Status.CONFIRMED);
    }

    public SupplyOrder rejectBySupplier() {
        return recordSupplierResponse(Status.SUPPLIER_REJECTED);
    }

    private SupplyOrder recordSupplierResponse(Status response) {
        require(Status.SENT, "Ответ можно зарегистрировать для отправленного заказа.");
        return withStatus(response);
    }

    public SupplyOrder dispatch() {
        require(Status.CONFIRMED, "Отгрузка возможна после подтверждения поставщика.");
        return withStatus(Status.DISPATCHED);
    }

    public SupplyOrder arrive() {
        require(Status.DISPATCHED, "Прибытие можно зарегистрировать после отгрузки.");
        return withStatus(Status.ARRIVED);
    }

    public SupplyOrder inspect(boolean passed, Map<UUID, LocalDate> expiries, LocalDate today) {
        if (status != Status.ARRIVED && status != Status.CHECKED) {
            throw new Rejected("Проверить можно прибывшую поставку до принятия или отклонения.");
        }
        List<SupplyLine> checked = lines;
        if (passed) {
            if (expiries.size() != lines.size()) {
                throw new Rejected("Укажите срок годности каждой строки этой поставки.");
            }
            checked = lines.stream().map(line -> {
                LocalDate expiry = expiries.get(line.id());
                if (expiry == null || expiry.isBefore(today)) {
                    throw new Rejected("Укажите действующий срок годности для каждой строки.");
                }
                return line.inspected(expiry);
            }).toList();
        }
        return new SupplyOrder(id, supplier, Status.CHECKED, passed, checked);
    }

    public SupplyOrder accept() {
        require(Status.CHECKED, "Приёмка возможна после проверки.");
        if (!Boolean.TRUE.equals(inspectionPassed)) {
            throw new Rejected("Поставка с отрицательной проверкой подлежит возврату.");
        }
        return withStatus(Status.ACCEPTED);
    }

    public SupplyOrder requestReturn() {
        require(Status.CHECKED, "Оформить возврат можно после проверки.");
        if (!Boolean.FALSE.equals(inspectionPassed)) {
            throw new Rejected("Для возврата требуется отрицательная проверка.");
        }
        return withStatus(Status.RETURN_REQUESTED);
    }

    public SupplyOrder confirmReturn() {
        require(Status.RETURN_REQUESTED, "Сначала оформите возврат.");
        return withStatus(Status.RETURNED);
    }

    private void require(Status required, String message) {
        if (status != required) {
            throw new Rejected(message);
        }
    }

    private SupplyOrder withStatus(Status next) {
        return new SupplyOrder(id, supplier, next, inspectionPassed, lines);
    }

    public enum Status {
        DRAFT, SENT, CONFIRMED, SUPPLIER_REJECTED, DISPATCHED, ARRIVED, CHECKED, ACCEPTED, RETURN_REQUESTED, RETURNED
    }

    public static final class Rejected extends IllegalStateException {
        private Rejected(String message) {
            super(message);
        }
    }
}
