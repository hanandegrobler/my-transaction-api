package com.bankhanande.mytransactionapi.category.model;

/**
 * One row of the category_rules table. MCC rules use mccFrom and mccTo (the same value for a single code), and
 * description rules use pattern, in capitals.
 */
public record CategoryRule(
        long id, int categoryId, MatchType matchType, Integer mccFrom, Integer mccTo, String pattern) {}
