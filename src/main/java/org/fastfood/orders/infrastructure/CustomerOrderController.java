package org.fastfood.orders.infrastructure;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.fastfood.orders.application.CreateDraftOrder;
import org.fastfood.orders.application.PlaceOrder;
import org.fastfood.orders.domain.CustomerOrder;
import org.fastfood.orders.domain.OrderItem;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class CustomerOrderController {
    private final CreateDraftOrder createDraftOrder;
    private final PlaceOrder placeOrder;

    CustomerOrderController(CreateDraftOrder createDraftOrder, PlaceOrder placeOrder) {
        this.createDraftOrder = createDraftOrder;
        this.placeOrder = placeOrder;
    }

    @PostMapping("/orders")
    @ResponseStatus(HttpStatus.CREATED)
    OrderState create(@Valid @RequestBody(required = false) DraftRequest request) {
        List<OrderItem> items = request == null || request.items() == null ? List.of() : request.items();
        CustomerOrder order = createDraftOrder.create(items);
        return new OrderState(order.id(), order.status());
    }

    @PostMapping("/orders/{id}/place")
    OrderState place(@PathVariable UUID id) {
        try {
            return placeOrder.place(id)
                    .map(order -> new OrderState(order.id(), order.status()))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        } catch (CustomerOrder.OrderRejected rejection) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, rejection.getMessage(), rejection);
        }
    }

    record DraftRequest(List<@NotNull OrderItem> items) {}

    record OrderState(UUID id, CustomerOrder.Status status) {}
}
