package com.example.mytransactionapi.insights;

import java.time.LocalDate;

/** The days a figure covers, both inclusive. */
public record DateRange(LocalDate from, LocalDate to) {
}
