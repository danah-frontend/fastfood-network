package org.fastfood.orders.infrastructure;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import org.fastfood.orders.application.CreateDraftOrder;
import org.fastfood.orders.application.OrderQueries;
import org.fastfood.orders.application.OrderSummary;
import org.fastfood.orders.application.OrderWorkflow;
import org.fastfood.orders.application.PlaceOrder;
import org.fastfood.orders.domain.CustomerOrder;
import org.fastfood.orders.domain.CustomerOrder.Status;
import org.fastfood.orders.domain.OrderItem;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/orders")
class OrderPageController {
    private static final List<Dish> MENU = List.of(
            new Dish("burger", "Бургер", new BigDecimal("245.50")),
            new Dish("fries", "Картофель фри", new BigDecimal("99.90")),
            new Dish("lemonade", "Лимонад", new BigDecimal("120.00")));

    private final CreateDraftOrder createDraftOrder;
    private final PlaceOrder placeOrder;
    private final OrderWorkflow workflow;
    private final OrderQueries queries;

    OrderPageController(CreateDraftOrder createDraftOrder, PlaceOrder placeOrder, OrderWorkflow workflow,
                        OrderQueries queries) {
        this.createDraftOrder = createDraftOrder;
        this.placeOrder = placeOrder;
        this.workflow = workflow;
        this.queries = queries;
    }

    @ModelAttribute("statusLabels")
    Map<Status, String> statusLabels() {
        return Map.of(Status.DRAFT, "Черновик", Status.PLACED, "На кухне", Status.COOKING, "Готовится",
                Status.READY, "К выдаче", Status.COMPLETED, "Выдан", Status.CANCELLED, "Отменён");
    }

    @GetMapping
    String board(Model model) {
        List<OrderSummary> orders = queries.summaries();
        model.addAttribute("groups", List.of(
                new OrderGroup("Кухонная доска", "На кухне пока нет заказов",
                        orders.stream().filter(order -> switch (order.status()) {
                            case PLACED, COOKING, READY -> true;
                            default -> false;
                        }).toList()),
                new OrderGroup("Черновики", "Черновиков пока нет",
                        orders.stream().filter(order -> order.status() == Status.DRAFT).toList()),
                new OrderGroup("История", "Выданных и отменённых заказов пока нет",
                        orders.stream().filter(order -> order.status() == Status.COMPLETED
                                || order.status() == Status.CANCELLED).toList())));
        return "orders/board";
    }

    @GetMapping("/{id}")
    String details(@PathVariable UUID id, Model model) {
        model.addAttribute("order", queries.find(id).orElseThrow(OrderPageController::orderNotFound));
        model.addAttribute("menu", MENU);
        return "orders/detail";
    }

    @PostMapping("/drafts")
    String createDraft() {
        return "redirect:/orders/" + createDraftOrder.create(List.of()).id();
    }

    @PostMapping("/{id}/lines")
    String addItem(@PathVariable UUID id, @RequestParam String dishCode, @RequestParam int quantity,
                   RedirectAttributes redirect) {
        return run(id, redirect, () -> {
            Dish dish = MENU.stream().filter(candidate -> candidate.code().equals(dishCode)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Выберите блюдо из меню"));
            return workflow.addItem(id, new OrderItem(dish.name(), quantity, dish.price()));
        });
    }

    @PostMapping("/{id}/lines/{lineId}/quantity")
    String changeQuantity(@PathVariable UUID id, @PathVariable UUID lineId, @RequestParam int quantity,
                          RedirectAttributes redirect) {
        return run(id, redirect, () -> workflow.changeQuantity(id, lineId, quantity));
    }

    @PostMapping("/{id}/lines/{lineId}/remove")
    String removeItem(@PathVariable UUID id, @PathVariable UUID lineId, RedirectAttributes redirect) {
        return run(id, redirect, () -> workflow.removeItem(id, lineId));
    }

    @PostMapping("/{id}/send")
    String place(@PathVariable UUID id, RedirectAttributes redirect) {
        return run(id, redirect, () -> placeOrder.place(id));
    }

    @PostMapping("/{id}/start")
    String start(@PathVariable UUID id, RedirectAttributes redirect) {
        return run(id, redirect, () -> workflow.startCooking(id));
    }

    @PostMapping("/{id}/lines/{lineId}/ready")
    String markReady(@PathVariable UUID id, @PathVariable UUID lineId, RedirectAttributes redirect) {
        return run(id, redirect, () -> workflow.markReady(id, lineId));
    }

    @PostMapping("/{id}/complete")
    String complete(@PathVariable UUID id, RedirectAttributes redirect) {
        return run(id, redirect, () -> workflow.complete(id));
    }

    @PostMapping("/{id}/cancel")
    String cancel(@PathVariable UUID id, RedirectAttributes redirect) {
        return run(id, redirect, () -> workflow.cancel(id));
    }

    private String run(UUID id, RedirectAttributes redirect, Supplier<Optional<CustomerOrder>> command) {
        try {
            command.get().orElseThrow(OrderPageController::orderNotFound);
        } catch (CustomerOrder.OrderRejected | IllegalArgumentException rejection) {
            redirect.addFlashAttribute("orderError", rejection.getMessage());
        }
        return "redirect:/orders/" + id;
    }

    private static ResponseStatusException orderNotFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Заказ не найден");
    }

    record Dish(String code, String name, BigDecimal price) {}

    record OrderGroup(String title, String emptyMessage, List<OrderSummary> orders) {}
}
