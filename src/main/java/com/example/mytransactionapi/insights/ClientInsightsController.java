package com.example.mytransactionapi.insights;

import java.time.LocalDate;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import com.example.mytransactionapi.api.ApiProperties;
import com.example.mytransactionapi.api.Period;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Figures about one client's transactions, worked out over a period. */
@RestController
@RequestMapping("/api/clients/{clientId}")
public class ClientInsightsController {

	private final InsightsRepository insights;

	private final ApiProperties api;

	public ClientInsightsController(InsightsRepository insights, ApiProperties api) {
		this.insights = insights;
		this.api = api;
	}

	/**
	 * Money in, money out and counts, per currency. from and to are whole days in the API's time zone, both
	 * inclusive. They default to the first of the current month and today.
	 */
	@GetMapping("/summary")
	public ClientSummaryDto summary(@PathVariable @Min(10_000_000) @Max(99_999_999) int clientId,
			@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
		Period period = Period.of(from, to, api.timeZone());
		return new ClientSummaryDto(clientId, period.from(), period.to(), api.timeZone().getId(),
				insights.summary(clientId, period));
	}

}
