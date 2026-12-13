package com.bankhanande.mytransactionapi.insights.controller;

import com.bankhanande.mytransactionapi.api.ApiProperties;
import com.bankhanande.mytransactionapi.api.Period;
import com.bankhanande.mytransactionapi.insights.dto.UncategorisedDto;
import com.bankhanande.mytransactionapi.insights.repository.PaymentPatternsRepository;
import com.bankhanande.mytransactionapi.insights.repository.PaymentPatternsRepository.UncategorisedCounts;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * How well the category rules work, across all clients. For the people who maintain the rules, not for clients:
 * it should be limited to them when the API gets security.
 */
@RestController
@RequestMapping("/api/insights")
public class CategorisationInsightsController {

    private final PaymentPatternsRepository patterns;

    private final ApiProperties api;

    public CategorisationInsightsController(PaymentPatternsRepository patterns, ApiProperties api) {
        this.patterns = patterns;
        this.api = api;
    }

    /**
     * The merchants of uncategorised transactions in the period, most common first: the rules most worth adding.
     * from and to default to the first of the current month and today.
     */
    @PreAuthorize("transactions-re")
    @GetMapping("/uncategorised")
    public UncategorisedDto uncategorised(
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
        Period period = Period.of(from, to, api.timeZone());
        UncategorisedCounts counts = patterns.uncategorisedCounts(period);
        return new UncategorisedDto(
                period.from(),
                period.to(),
                api.timeZone().getId(),
                counts.total(),
                counts.withoutDescription(),
                patterns.uncategorised(period, limit, api.timeZone()));
    }
}
