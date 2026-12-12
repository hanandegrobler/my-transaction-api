package com.example.mytransactionapi.insights;

import static com.example.mytransactionapi.api.RequestParams.yearMonth;

import java.time.LocalDate;
import java.time.YearMonth;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import com.example.mytransactionapi.api.ApiProperties;
import com.example.mytransactionapi.api.Period;
import com.example.mytransactionapi.insights.SpendingInsights.PeriodsToCompare;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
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
public class ClientInsightsController {

	private final InsightsRepository insights;

	private final SpendingInsights spending;

	private final ApiProperties api;

	public ClientInsightsController(InsightsRepository insights, SpendingInsights spending, ApiProperties api) {
		this.insights = insights;
		this.spending = spending;
		this.api = api;
	}

	/** Money in, money out and counts, per currency. */
	@GetMapping("/summary")
	public ClientSummaryDto summary(@PathVariable @Min(10_000_000) @Max(99_999_999) int clientId,
			@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
		Period period = Period.of(from, to, api.timeZone());
		return new ClientSummaryDto(clientId, period.from(), period.to(), zone(), insights.summary(clientId, period));
	}

	/** Spending per category, biggest first, with each category's share, per currency. */
	@GetMapping("/spending-by-category")
	public SpendingByCategoryDto spendingByCategory(@PathVariable @Min(10_000_000) @Max(99_999_999) int clientId,
			@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
		Period period = Period.of(from, to, api.timeZone());
		return new SpendingByCategoryDto(clientId, period.from(), period.to(), zone(),
				spending.byCategory(clientId, period));
	}

	/**
	 * Money in and out per month, for the given number of months up to and including the month in to (yyyy-MM,
	 * default the current month). Months without transactions are included with zeros.
	 */
	@GetMapping("/monthly")
	public MonthlyDto monthly(@PathVariable @Min(10_000_000) @Max(99_999_999) int clientId,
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
	public SpendingComparisonDto spendingComparison(@PathVariable @Min(10_000_000) @Max(99_999_999) int clientId,
			@RequestParam(required = false) String month) {
		YearMonth compared = (month != null) ? yearMonth("month", month) : currentMonth();
		PeriodsToCompare periods = SpendingInsights.periodsToCompare(compared, LocalDate.now(api.timeZone()),
				api.timeZone());
		return new SpendingComparisonDto(clientId, compared, zone(), range(periods.current()),
				range(periods.previous()), spending.comparison(clientId, periods.current(), periods.previous()));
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
