package com.bankhanande.mytransactionapi.category.dto;

import com.bankhanande.mytransactionapi.category.model.CategoryRule;
import com.bankhanande.mytransactionapi.category.model.MatchType;

/** A category rule as the API shows it. MCC rules have mccFrom and mccTo; description rules have pattern. */
public record CategoryRuleDto(long id, MatchType matchType, String pattern, Integer mccFrom, Integer mccTo) {

    public static CategoryRuleDto from(CategoryRule rule) {
        return new CategoryRuleDto(rule.id(), rule.matchType(), rule.pattern(), rule.mccFrom(), rule.mccTo());
    }

    /** One sentence saying why a transaction matched this rule. */
    public String explanation() {
        return switch (matchType) {
            case DESCRIPTION_STARTS_WITH -> "The description starts with \"" + pattern + "\"";
            case DESCRIPTION_CONTAINS -> "The description contains \"" + pattern + "\"";
            case MCC ->
                mccFrom.equals(mccTo)
                        ? "The merchant category code is " + code(mccFrom)
                        : "The merchant category code is between " + code(mccFrom) + " and " + code(mccTo);
        };
    }

    private static String code(int mcc) {
        return "%04d".formatted(mcc);
    }
}
