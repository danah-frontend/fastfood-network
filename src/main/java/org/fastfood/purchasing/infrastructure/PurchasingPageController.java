package org.fastfood.purchasing.infrastructure;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.fastfood.inventory.application.InventoryCatalog;
import org.fastfood.inventory.domain.StockRejected;
import org.fastfood.purchasing.application.AcceptProducts;
import org.fastfood.purchasing.application.PurchasingWorkflow;
import org.fastfood.purchasing.domain.SupplyOrder;
import org.fastfood.purchasing.domain.SupplyOrder.Status;
import org.fastfood.shared.RestaurantCalendar;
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
@RequestMapping("/purchasing")
class PurchasingPageController {
    private final PurchasingWorkflow purchasing;
    private final AcceptProducts acceptance;
    private final InventoryCatalog catalog;
    private final RestaurantCalendar calendar;

    PurchasingPageController(PurchasingWorkflow purchasing, AcceptProducts acceptance, InventoryCatalog catalog,
                             RestaurantCalendar calendar) {
        this.purchasing = purchasing;
        this.acceptance = acceptance;
        this.catalog = catalog;
        this.calendar = calendar;
    }

    @ModelAttribute("supplyStatuses")
    Map<Status, String> statuses() {
        return Map.of(Status.DRAFT, "Черновик", Status.SENT, "Ожидает ответа", Status.CONFIRMED, "Подтверждена",
                Status.SUPPLIER_REJECTED, "Поставщик отказал", Status.DISPATCHED, "Отгружена",
                Status.ARRIVED, "Прибыла", Status.CHECKED, "Проверена", Status.ACCEPTED, "Принята и оприходована",
                Status.RETURN_REQUESTED, "Оформлен возврат", Status.RETURNED, "Возвращена");
    }

    @GetMapping
    String index(@RequestParam(required = false) String product, Model model) {
        var balances = catalog.balances();
        model.addAttribute("balances", balances);
        model.addAttribute("selectedProduct", product);
        balances.stream().filter(item -> item.product().code().equals(product) && item.belowThreshold())
                .findFirst().ifPresent(item -> {
                    model.addAttribute("proposedQuantity", item.product().reorderPoint().subtract(item.available()));
                    model.addAttribute("deficitProduct", item.product().name());
                });
        model.addAttribute("supplies", purchasing.summaries());
        return "purchasing/index";
    }

    @GetMapping("/{id}")
    String detail(@PathVariable UUID id, Model model) {
        model.addAttribute("supply", purchasing.find(id).orElseThrow(PurchasingPageController::notFound));
        var products = catalog.balances().stream().map(balance -> balance.product()).toList();
        model.addAttribute("products", products);
        model.addAttribute("productNames", products.stream().collect(Collectors.toMap(
                item -> item.code(), item -> item.name())));
        model.addAttribute("today", calendar.today());
        return "purchasing/detail";
    }

    @PostMapping("/drafts")
    String create(@RequestParam String supplier, @RequestParam(required = false) String product,
                  @RequestParam(required = false) BigDecimal quantity, RedirectAttributes redirect) {
        try {
            return "redirect:/purchasing/" + purchasing.createDraft(supplier, product, quantity).id();
        } catch (IllegalArgumentException | StockRejected rejected) {
            redirect.addFlashAttribute("supplyError", rejected.getMessage());
            redirect.addAttribute("product", product);
            return "redirect:/purchasing";
        }
    }

    @PostMapping("/{id}/lines")
    String addLine(@PathVariable UUID id, @RequestParam String product, @RequestParam BigDecimal quantity,
                   RedirectAttributes redirect) {
        try {
            purchasing.addLine(id, product, quantity).orElseThrow(PurchasingPageController::notFound);
        } catch (IllegalArgumentException | SupplyOrder.Rejected | StockRejected rejected) {
            redirect.addFlashAttribute("supplyError", rejected.getMessage());
        }
        return "redirect:/purchasing/" + id;
    }

    @PostMapping("/{id}/inspect")
    String inspect(@PathVariable UUID id, @RequestParam boolean passed,
                   @RequestParam(required = false) List<UUID> lineId,
                   @RequestParam(required = false) List<String> expiry, RedirectAttributes redirect) {
        try {
            var dates = passed ? inspectionDates(lineId, expiry) : Map.<UUID, LocalDate>of();
            purchasing.inspect(id, passed, dates).orElseThrow(PurchasingPageController::notFound);
        } catch (IllegalArgumentException | SupplyOrder.Rejected rejected) {
            redirect.addFlashAttribute("supplyError", rejected.getMessage());
        } catch (DateTimeParseException invalidDate) {
            redirect.addFlashAttribute("supplyError", "Укажите действующий срок годности для каждой строки.");
        }
        return "redirect:/purchasing/" + id;
    }

    @PostMapping("/{id}/{action}")
    String act(@PathVariable UUID id, @PathVariable String action, RedirectAttributes redirect) {
        try {
            var result = switch (action) {
                case "send" -> purchasing.send(id);
                case "confirm" -> purchasing.confirmBySupplier(id);
                case "decline" -> purchasing.rejectBySupplier(id);
                case "dispatch" -> purchasing.dispatch(id);
                case "arrive" -> purchasing.arrive(id);
                case "accept" -> acceptance.accept(id);
                case "return" -> purchasing.requestReturn(id);
                case "confirm-return" -> purchasing.confirmReturn(id);
                default -> throw notFound();
            };
            result.orElseThrow(PurchasingPageController::notFound);
        } catch (SupplyOrder.Rejected | StockRejected rejected) {
            redirect.addFlashAttribute("supplyError", rejected.getMessage());
        }
        return "redirect:/purchasing/" + id;
    }

    private Map<UUID, LocalDate> inspectionDates(List<UUID> ids, List<String> dates) {
        if (ids == null || dates == null || ids.size() != dates.size()) {
            throw new IllegalArgumentException("Укажите срок годности для каждой строки.");
        }
        Map<UUID, LocalDate> result = new HashMap<>();
        for (int index = 0; index < ids.size(); index++) {
            if (result.put(ids.get(index), LocalDate.parse(dates.get(index))) != null) {
                throw new IllegalArgumentException("Каждую строку нужно проверить один раз.");
            }
        }
        return result;
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Поставка не найдена.");
    }
}
