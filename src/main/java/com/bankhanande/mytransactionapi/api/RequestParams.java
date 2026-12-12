package com.bankhanande.mytransactionapi.api;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Helpers for reading request parameters, with a 400 response that says what is allowed. */
public final class RequestParams {

    private RequestParams() {}

    /** Reads an enum value, ignoring case. Null stays null. */
    public static <E extends Enum<E>> E enumValue(Class<E> type, String parameter, String value) {
        if (value == null) {
            return null;
        }
        try {
            return Enum.valueOf(type, value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            String allowed = Arrays.stream(type.getEnumConstants())
                    .map(e -> e.name().toLowerCase(Locale.ROOT))
                    .collect(Collectors.joining(", "));
            throw badRequest("'" + parameter + "' must be one of: " + allowed);
        }
    }

    /** Reads a month as yyyy-MM, such as 2026-11. Null stays null. */
    public static YearMonth yearMonth(String parameter, String value) {
        if (value == null) {
            return null;
        }
        try {
            return YearMonth.parse(value.strip());
        } catch (DateTimeParseException ex) {
            throw badRequest("'" + parameter + "' must be a month such as 2026-11");
        }
    }

    public static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
