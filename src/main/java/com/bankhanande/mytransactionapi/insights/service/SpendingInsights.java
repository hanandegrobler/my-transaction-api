package com.bankhanande.mytransactionapi.insights.service;

import com.bankhanande.mytransactionapi.api.Period;
import com.bankhanande.mytransactionapi.insights.dto.MonthlyDto.CurrencyMonths;
import com.bankhanande.mytransactionapi.insights.dto.MonthlyDto.MonthTotals;
import com.bankhanande.mytransactionapi.insights.dto.SpendingByCategoryDto.CategorySpending;
import com.bankhanande.mytransactionapi.insights.dto.SpendingByCategoryDto.CurrencySpending;
import com.bankhanande.mytransactionapi.insights.dto.SpendingComparisonDto.CategoryChange;
import com.bankhanande.mytransactionapi.insights.dto.SpendingComparisonDto.CurrencyComparison;
import com.bankhanande.mytransactionapi.insights.repository.InsightsRepository;
import com.bankhanande.mytransactionapi.insights.repository.InsightsRepository.CategoryRow;
import com.bankhanande.mytransactionapi.insights.repository.InsightsRepository.ChangeRow;
import com.bankhanande.mytransactionapi.insights.repository.InsightsRepository.MonthRow;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/** Builds the spending figures from the rows {@link InsightsRepository} returns. */
@Service
public class SpendingInsights {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final InsightsRepository insights;

    public SpendingInsights(InsightsRepository insights) {
        this.insights = insights;
    }

    public List<CurrencySpending> byCategory(int clientId, Period period) {
        List<CurrencySpending> currencies = new ArrayList<>();
        byCurrency(insights.spendingByCategory(clientId, period), CategoryRow::currency)
                .forEach((currency, rows) -> {
                    BigDecimal total = rows.stream().map(CategoryRow::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
                    long count = rows.stream().mapToLong(CategoryRow::count).sum();
                    List<CategorySpending> categories = rows.stream()
                            .map(row -> new CategorySpending(
                                    row.code(), row.name(), row.amount(), row.count(), percent(row.amount(), total)))
                            .toList();
                    currencies.add(new CurrencySpending(currency, total, count, categories));
                });
        return currencies;
    }

    /** Totals for every month from first to last, both inclusive, per currency the client used in them. */
    public List<CurrencyMonths> monthly(int clientId, YearMonth first, YearMonth last, ZoneId zone) {
        Period period = Period.of(first.atDay(1), last.atEndOfMonth(), zone);
        int monthCount = (int) (first.until(last, ChronoUnit.MONTHS) + 1);
        List<CurrencyMonths> currencies = new ArrayList<>();
        byCurrency(insights.monthly(clientId, period, zone), MonthRow::currency).forEach((currency, rows) -> {
            Map<YearMonth, MonthRow> byMonth = rows.stream().collect(Collectors.toMap(MonthRow::month, row -> row));
            List<MonthTotals> months = new ArrayList<>(monthCount);
            BigDecimal totalIn = BigDecimal.ZERO;
            BigDecimal totalOut = BigDecimal.ZERO;
            for (YearMonth month = first; !month.isAfter(last); month = month.plusMonths(1)) {
                MonthRow row = byMonth.get(month);
                BigDecimal in = (row != null) ? row.moneyIn() : BigDecimal.ZERO;
                BigDecimal out = (row != null) ? row.moneyOut() : BigDecimal.ZERO;
                months.add(
                        new MonthTotals(month, in, out, in.subtract(out), (row != null) ? row.transactionCount() : 0));
                totalIn = totalIn.add(in);
                totalOut = totalOut.add(out);
            }
            BigDecimal divisor = BigDecimal.valueOf(monthCount);
            currencies.add(new CurrencyMonths(
                    currency,
                    totalIn.divide(divisor, 2, RoundingMode.HALF_UP),
                    totalOut.divide(divisor, 2, RoundingMode.HALF_UP),
                    months));
        });
        return currencies;
    }

    public List<CurrencyComparison> comparison(int clientId, Period current, Period previous) {
        List<CurrencyComparison> currencies = new ArrayList<>();
        byCurrency(insights.spendingInTwoPeriods(clientId, current, previous), ChangeRow::currency)
                .forEach((currency, rows) -> {
                    BigDecimal thisTotal =
                            rows.stream().map(ChangeRow::thisPeriod).reduce(BigDecimal.ZERO, BigDecimal::add);
                    BigDecimal previousTotal =
                            rows.stream().map(ChangeRow::previousPeriod).reduce(BigDecimal.ZERO, BigDecimal::add);
                    List<CategoryChange> categories = rows.stream()
                            .map(row -> new CategoryChange(
                                    row.code(),
                                    row.name(),
                                    row.thisPeriod(),
                                    row.previousPeriod(),
                                    row.thisPeriod().subtract(row.previousPeriod()),
                                    change(row.thisPeriod(), row.previousPeriod())))
                            // Biggest change first, up or down
                            .sorted(Comparator.comparing(
                                            (CategoryChange c) -> c.change().abs())
                                    .reversed()
                                    .thenComparing(CategoryChange::code))
                            .toList();
                    currencies.add(new CurrencyComparison(
                            currency,
                            thisTotal,
                            previousTotal,
                            thisTotal.subtract(previousTotal),
                            change(thisTotal, previousTotal),
                            categories));
                });
        return currencies;
    }

    /**
     * The two periods to compare for a month. A past month is compared whole with the whole month before. The
     * current month is compared from the 1st to today, with the same days of the month before (up to its last day).
     */
    public static PeriodsToCompare periodsToCompare(YearMonth month, LocalDate today, ZoneId zone) {
        YearMonth before = month.minusMonths(1);
        if (month.equals(YearMonth.from(today))) {
            int day = today.getDayOfMonth();
            return new PeriodsToCompare(
                    Period.of(month.atDay(1), today, zone),
                    Period.of(before.atDay(1), before.atDay(Math.min(day, before.lengthOfMonth())), zone));
        }
        return new PeriodsToCompare(
                Period.of(month.atDay(1), month.atEndOfMonth(), zone),
                Period.of(before.atDay(1), before.atEndOfMonth(), zone));
    }

    /** A period and the one it is compared with. */
    public record PeriodsToCompare(Period current, Period previous) {}

    /** part as a percentage of whole, to 1 decimal. */
    static BigDecimal percent(BigDecimal part, BigDecimal whole) {
        return (whole.signum() == 0)
                ? BigDecimal.ZERO.setScale(1)
                : part.multiply(HUNDRED).divide(whole, 1, RoundingMode.HALF_UP);
    }

    /** The change from before to now as a percentage of before, to 1 decimal, or null if before is zero. */
    static BigDecimal change(BigDecimal now, BigDecimal before) {
        return (before.signum() == 0)
                ? null
                : now.subtract(before).multiply(HUNDRED).divide(before, 1, RoundingMode.HALF_UP);
    }

    /** Groups rows by currency, keeping the order the query returned them in. */
    private static <R> Map<String, List<R>> byCurrency(List<R> rows, Function<R, String> currency) {
        return rows.stream().collect(Collectors.groupingBy(currency, LinkedHashMap::new, Collectors.toList()));
    }
}
