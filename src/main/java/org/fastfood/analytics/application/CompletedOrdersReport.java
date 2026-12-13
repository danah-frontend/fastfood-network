package org.fastfood.analytics.application;

import java.time.LocalDate;
import java.time.ZoneId;

import org.fastfood.shared.RestaurantCalendar;
import org.springframework.stereotype.Service;

@Service
public class CompletedOrdersReport {
    private final CompletedOrdersQuery query;
    private final RestaurantCalendar calendar;

    public CompletedOrdersReport(CompletedOrdersQuery query, RestaurantCalendar calendar) {
        this.query = query;
        this.calendar = calendar;
    }

    public LocalDate today() {
        return calendar.today();
    }

    public ZoneId restaurantZone() {
        return calendar.zone();
    }

    public CompletedOrdersStats summarize(LocalDate from, LocalDate through) {
        if (from.isAfter(through)) {
            throw new IllegalArgumentException("Дата начала должна быть не позже даты окончания.");
        }
        return query.summarize(from.atStartOfDay(calendar.zone()).toInstant(),
                through.plusDays(1).atStartOfDay(calendar.zone()).toInstant());
    }
}
