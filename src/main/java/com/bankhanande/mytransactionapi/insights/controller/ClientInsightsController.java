package com.bankhanande.mytransactionapi.insights.controller;

import static com.bankhanande.mytransactionapi.api.RequestParams.yearMonth;

import com.bankhanande.mytransactionapi.api.ApiProperties;
import com.bankhanande.mytransactionapi.api.Period;
import com.bankhanande.mytransactionapi.insights.config.InsightsProperties;
import com.bankhanande.mytransactionapi.insights.config.InsightsProperties.Recurring;
import com.bankhanande.mytransactionapi.insights.config.InsightsProperties.Unusual;
import com.bankhanande.mytransactionapi.insights.dto.ClientSummaryDto;
import com.bankhanande.mytransactionapi.insights.dto.MonthlyDto;
import com.bankhanande.mytransactionapi.insights.dto.RecurringDto;
import com.bankhanande.mytransactionapi.insights.dto.SpendingByCategoryDto;
import com.bankhanande.mytransactionapi.insights.dto.SpendingComparisonDto;
import com.bankhanande.mytransactionapi.insights.dto.SpendingComparisonDto.DateRange;
import com.bankhanande.mytransactionapi.insights.dto.TopMerchantsDto;
import com.bankhanande.mytransactionapi.insights.dto.TopMerchantsDto.CurrencyMerchants;
import com.bankhanande.mytransactionapi.insights.dto.TopMerchantsDto.MerchantSpending;
import com.bankhanande.mytransactionapi.insights.dto.UnusualDto;
import com.bankhanande.mytransactionapi.insights.repository.InsightsRepository;
import com.bankhanande.mytransactionapi.insights.repository.PaymentPatternsRepository;
import com.bankhanande.mytransactionapi.insights.repository.PaymentPatternsRepository.MerchantRow;
import com.bankhanande.mytransactionapi.insights.service.RecurringPayments;
import com.bankhanande.mytransactionapi.insights.service.SpendingInsights;
import com.bankhanande.mytransactionapi.insights.service.SpendingInsights.PeriodsToCompare;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Figures about one client's transactions, worked out over a period. from and to are whole days in the API's time
 * zone, both inclusive, and default to the first of the current month and today. Spending means DEBIT transactions.
 */
@RestController
@RequestMapping("/api/clients/{clientId}")
// Every method here takes the clientId: support and systems may read any client, a customer only their own
@PreAuthorize("@clientAccess.canRead(authentication, #clientId)")
public class ClientInsightsController {

    private final InsightsRepository insights;

    private final SpendingInsights spending;

    private final PaymentPatternsRepository patterns;

    private final ApiProperties api;

    private final InsightsProperties thresholds;

    public ClientInsightsController(
            InsightsRepository insights,
            SpendingInsights spending,
            PaymentPatternsRepository patterns,
            ApiProperties api,
            InsightsProperties thresholds) {
        this.insights = insights;
        this.spending = spending;
        this.patterns = patterns;
        this.api = api;
        this.thresholds = thresholds;
    }

    /** Money in, money out and counts, per currency. */
    @GetMapping("/summary")
    public ClientSummaryDto summary(
            @PathVariable @Min(10_000_000) @Max(99_999_999) int clientId,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
        Period period = Period.of(from, to, api.timeZone());
        return new ClientSummaryDto(clientId, period.from(), period.to(), zone(), insights.summary(clientId, period));
    }

    /** Spending per category, biggest first, with each category's share, per currency. */
    @GetMapping("/spending-by-category")
    public SpendingByCategoryDto spendingByCategory(
            @PathVariable @Min(10_000_000) @Max(99_999_999) int clientId,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
        Period period = Period.of(from, to, api.timeZone());
        return new SpendingByCategoryDto(
                clientId, period.from(), period.to(), zone(), spending.byCategory(clientId, period));
    }

    /**
     * Money in and out per month, for the given number of months up to and including the month in to (yyyy-MM,
     * default the current month). Months without transactions are included with zeros.
     */
    @GetMapping("/monthly")
    public MonthlyDto monthly(
            @PathVariable @Min(10_000_000) @Max(99_999_999) int clientId,
            @RequestParam(defaultValue = "12") @Min(1) @Max(36) int months,
            @RequestParam(required = false) String to) {
        YearMonth last = (to != null) ? yearMonth("to", to) : currentMonth();
        YearMonth first = last.minusMonths(months - 1L);
        return new MonthlyDto(clientId, first, last, zone(), spending.monthly(clientId, first, last, api.timeZone()));
    }

    /**
     * A month's spending (yyyy-MM, default the current month) against the month before, per category. The current
     * month so far is compared with the same days of the month before.
     */
    @GetMapping("/spending-comparison")
    public SpendingComparisonDto spendingComparison(
            @PathVariable @Min(10_000_000) @Max(99_999_999) int clientId,
            @RequestParam(required = false) String month) {
        YearMonth compared = (month != null) ? yearMonth("month", month) : currentMonth();
        PeriodsToCompare periods =
                SpendingInsights.periodsToCompare(compared, LocalDate.now(api.timeZone()), api.timeZone());
        return new SpendingComparisonDto(
                clientId,
                compared,
                zone(),
                range(periods.current()),
                range(periods.previous()),
                spending.comparison(clientId, periods.current(), periods.previous()));
    }

    /** The merchants the client spent most at, per currency. A merchant is the description without numbers or symbols. */
    @GetMapping("/top-merchants")
    public TopMerchantsDto topMerchants(
            @PathVariable @Min(10_000_000) @Max(99_999_999) int clientId,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) int limit) {
        Period period = Period.of(from, to, api.timeZone());
        List<CurrencyMerchants> currencies = new ArrayList<>();
        patterns.topMerchants(clientId, period, limit, api.timeZone()).stream()
                .collect(Collectors.groupingBy(MerchantRow::currency, LinkedHashMap::new, Collectors.toList()))
                .forEach((currency, rows) -> currencies.add(new CurrencyMerchants(
                        currency,
                        rows.stream()
                                .map(row -> new MerchantSpending(
                                        row.merchant(),
                                        row.category(),
                                        row.total(),
                                        row.count(),
                                        row.total().divide(BigDecimal.valueOf(row.count()), 2, RoundingMode.HALF_UP),
                                        row.lastPaid()))
                                .toList())));
        return new TopMerchantsDto(clientId, period.from(), period.to(), zone(), currencies);
    }

    /**
     * Payments that repeat about once a month, such as subscriptions and debit orders, found in the last
     * app.insights.recurring.lookback-months months.
     */
    @GetMapping("/recurring")
    public RecurringDto recurring(@PathVariable @Min(10_000_000) @Max(99_999_999) int clientId) {
        LocalDate today = LocalDate.now(api.timeZone());
        Recurring settings = thresholds.recurring();
        Period period = Period.of(today.minusMonths(settings.lookbackMonths()), today, api.timeZone());
        return new RecurringDto(
                clientId,
                period.from(),
                period.to(),
                zone(),
                RecurringPayments.find(patterns.payments(clientId, period, api.timeZone()), settings, today));
    }

    /**
     * Payments in the period far above what the client usually pays in the same category: more than
     * app.insights.unusual.factor times the median, over the history months up to the end of the period.
     */
    @GetMapping("/unusual")
    public UnusualDto unusual(
            @PathVariable @Min(10_000_000) @Max(99_999_999) int clientId,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int limit) {
        Period period = Period.of(from, to, api.timeZone());
        Unusual settings = thresholds.unusual();
        LocalDate historyFrom = period.to().plusDays(1).minusMonths(settings.historyMonths());
        if (historyFrom.isAfter(period.from())) {
            historyFrom = period.from();
        }
        return new UnusualDto(
                clientId,
                period.from(),
                period.to(),
                zone(),
                settings.factor(),
                historyFrom,
                patterns.unusual(
                        clientId,
                        period,
                        historyFrom.atStartOfDay(api.timeZone()).toInstant(),
                        settings.factor(),
                        settings.minHistory(),
                        limit));
    }

    private YearMonth currentMonth() {
        return YearMonth.now(api.timeZone());
    }

    private String zone() {
        return api.timeZone().getId();
    }

    private static DateRange range(Period period) {
        return new DateRange(period.from(), period.to());
    }
}
