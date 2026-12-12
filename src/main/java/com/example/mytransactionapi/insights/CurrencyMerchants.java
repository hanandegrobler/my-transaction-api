package com.example.mytransactionapi.insights;

import java.util.List;

/** The merchants a client spent most at in one currency, biggest total first. */
public record CurrencyMerchants(String currency, List<MerchantSpending> merchants) {
}
