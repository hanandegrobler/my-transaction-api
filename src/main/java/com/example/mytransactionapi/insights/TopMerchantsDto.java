package com.example.mytransactionapi.insights;

import java.time.LocalDate;
import java.util.List;

public record TopMerchantsDto(
        int clientId, LocalDate from, LocalDate to, String timeZone, List<CurrencyMerchants> currencies) {}
