package com.bankhanande.mytransactionapi.api;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * A range of whole days, from and to inclusive, in the API's time zone. start() and end() are the instants to query
 * with: start of the first day, and start of the day after the last (exclusive).
 */
public record Period(LocalDate from, LocalDate to, Instant start, Instant end) {

    /**
     * Builds a period from optional request parameters. Missing dates default to the start of the current month and
     * today.
     * @throws ResponseStatusException 400 if from is after to
     */
    public static Period of(LocalDate from, LocalDate to, ZoneId zone) {
        LocalDate today = LocalDate.now(zone);
        LocalDate first = (from != null) ? from : (to != null ? to : today).withDayOfMonth(1);
        LocalDate last = (to != null) ? to : today;
        if (first.isAfter(last)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "'from' (" + first + ") must not be after 'to' (" + last + ")");
        }
        return new Period(
                first,
                last,
                first.atStartOfDay(zone).toInstant(),
                last.plusDays(1).atStartOfDay(zone).toInstant());
    }

    /** Like {@link #of}, but a missing date means no limit on that side. */
    public static Period optional(LocalDate from, LocalDate to, ZoneId zone) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "'from' (" + from + ") must not be after 'to' (" + to + ")");
        }
        return new Period(
                from,
                to,
                (from != null) ? from.atStartOfDay(zone).toInstant() : null,
                (to != null) ? to.plusDays(1).atStartOfDay(zone).toInstant() : null);
    }
}
