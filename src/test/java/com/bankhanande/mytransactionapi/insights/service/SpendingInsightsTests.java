package com.bankhanande.mytransactionapi.insights.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.bankhanande.mytransactionapi.insights.service.SpendingInsights.PeriodsToCompare;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class SpendingInsightsTests {

    private static final ZoneId JOHANNESBURG = ZoneId.of("Africa/Johannesburg");

    @Test
    void comparesAPastMonthWholeWithTheWholeMonthBefore() {
        PeriodsToCompare periods =
                SpendingInsights.periodsToCompare(YearMonth.of(2026, 3), LocalDate.of(2026, 12, 12), JOHANNESBURG);

        assertThat(periods.current().from()).isEqualTo(LocalDate.of(2026, 3, 1));
        assertThat(periods.current().to()).isEqualTo(LocalDate.of(2026, 3, 31));
        assertThat(periods.previous().from()).isEqualTo(LocalDate.of(2026, 2, 1));
        assertThat(periods.previous().to()).isEqualTo(LocalDate.of(2026, 2, 28));
    }

    @Test
    void comparesTheCurrentMonthSoFarWithTheSameDaysOfTheMonthBefore() {
        PeriodsToCompare periods =
                SpendingInsights.periodsToCompare(YearMonth.of(2026, 12), LocalDate.of(2026, 12, 12), JOHANNESBURG);

        assertThat(periods.current().from()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(periods.current().to()).isEqualTo(LocalDate.of(2026, 12, 12));
        assertThat(periods.previous().from()).isEqualTo(LocalDate.of(2026, 11, 1));
        assertThat(periods.previous().to()).isEqualTo(LocalDate.of(2026, 11, 12));
    }

    @Test
    void stopsAtTheLastDayOfAShorterMonthBefore() {
        PeriodsToCompare periods =
                SpendingInsights.periodsToCompare(YearMonth.of(2027, 3), LocalDate.of(2027, 3, 31), JOHANNESBURG);

        assertThat(periods.previous().to()).isEqualTo(LocalDate.of(2027, 2, 28));
    }

    @Test
    void periodsStartAtMidnightInJohannesburg() {
        PeriodsToCompare periods =
                SpendingInsights.periodsToCompare(YearMonth.of(2026, 3), LocalDate.of(2026, 12, 12), JOHANNESBURG);

        assertThat(periods.current().start()).hasToString("2026-02-28T22:00:00Z");
        assertThat(periods.current().end()).hasToString("2026-03-31T22:00:00Z");
    }

    @Test
    void roundsPercentagesToOneDecimal() {
        assertThat(SpendingInsights.percent(new BigDecimal("1"), new BigDecimal("3")))
                .isEqualByComparingTo("33.3");
        assertThat(SpendingInsights.percent(new BigDecimal("2"), new BigDecimal("3")))
                .isEqualByComparingTo("66.7");
        assertThat(SpendingInsights.percent(BigDecimal.ONE, BigDecimal.ZERO)).isEqualByComparingTo("0");
    }

    @Test
    void hasNoChangePercentWhenNothingWasSpentBefore() {
        assertThat(SpendingInsights.change(new BigDecimal("1150"), new BigDecimal("900")))
                .isEqualByComparingTo("27.8");
        assertThat(SpendingInsights.change(new BigDecimal("50"), new BigDecimal("100")))
                .isEqualByComparingTo("-50.0");
        assertThat(SpendingInsights.change(BigDecimal.TEN, BigDecimal.ZERO)).isNull();
    }
}
