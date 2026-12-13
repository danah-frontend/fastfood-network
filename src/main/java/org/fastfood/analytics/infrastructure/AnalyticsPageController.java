package org.fastfood.analytics.infrastructure;

import java.time.DateTimeException;
import java.time.LocalDate;

import jakarta.servlet.http.HttpServletResponse;
import org.fastfood.analytics.application.AnalyticsUnavailable;
import org.fastfood.analytics.application.CompletedOrdersReport;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
class AnalyticsPageController {
    private final CompletedOrdersReport report;

    AnalyticsPageController(CompletedOrdersReport report) {
        this.report = report;
    }

    @GetMapping("/analytics")
    String show(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                Model model, HttpServletResponse response) {
        LocalDate through = to == null ? report.today() : to;
        LocalDate start = from == null ? through.minusDays(6) : from;
        model.addAttribute("fromDate", start);
        model.addAttribute("toDate", through);
        model.addAttribute("restaurantZone", report.restaurantZone());
        try {
            model.addAttribute("stats", report.summarize(start, through));
        } catch (IllegalArgumentException | DateTimeException | ArithmeticException invalidPeriod) {
            response.setStatus(HttpStatus.BAD_REQUEST.value());
            model.addAttribute("reportError", "Укажите корректные даты. Начало периода должно быть не позже окончания.");
        } catch (AnalyticsUnavailable unavailable) {
            response.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
            model.addAttribute("reportError", "Отчёт временно недоступен. Попробуйте обновить страницу позже.");
        }
        return "analytics/report";
    }
}
