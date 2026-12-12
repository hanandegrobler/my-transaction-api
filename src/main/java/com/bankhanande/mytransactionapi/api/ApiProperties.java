package com.bankhanande.mytransactionapi.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Settings for the API, from app.api.*.
 * @param timeZone the time zone that dates in requests (from, to, months) are read in. A transaction at 00:30 on
 * 1 December in Johannesburg is still 30 November in UTC, so this decides which day and month it counts towards.
 * @param defaultPageSize how many transactions a page has when the request doesn't say
 * @param maxPageSize the most transactions one page can have
 */
@Validated
@ConfigurationProperties("app.api")
public record ApiProperties(
        @NotNull @DefaultValue("Africa/Johannesburg") ZoneId timeZone,
        @Min(1) @DefaultValue("50") int defaultPageSize,
        @Min(1) @Max(1000) @DefaultValue("200") int maxPageSize) {}
