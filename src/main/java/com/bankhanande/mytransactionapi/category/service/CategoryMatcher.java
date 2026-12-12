package com.bankhanande.mytransactionapi.category.service;

import com.bankhanande.mytransactionapi.category.model.CategoryRule;
import com.bankhanande.mytransactionapi.category.model.MatchType;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Works out a transaction's category from its description and merchant category code (MCC), using the rules in the
 * category_rules table.
 *
 * <p>
 * The rules are tried in this order, and the first group with a match decides:
 * <ol>
 * <li>Description rules. If several match, the longest pattern wins.</li>
 * <li>MCC rules. If several match, the narrowest range wins.</li>
 * <li>Otherwise the transaction is uncategorised.</li>
 * </ol>
 *
 * <p>
 * Everything is worked out when the matcher is built, so matching is fast and doesn't allocate, and the matcher never
 * changes afterwards. That makes it safe to share between consumer threads. Rule changes take effect when the app
 * restarts.
 */
public final class CategoryMatcher {

    /** Every MCC has 4 digits, so there are 10,000 of them. */
    private static final int MCC_COUNT = 10_000;

    /** What decided a transaction's category. */
    public enum MatchedBy {
        DESCRIPTION,
        MCC,
        NONE;

        /** The value used for the metric tag. */
        public String tag() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** The result: the category, and the rule that chose it (null when nothing matched). */
    public record Match(int categoryId, Long ruleId, MatchedBy matchedBy) {}

    private record DescriptionRule(String pattern, boolean startsWith, Match match) {}

    /** One slot per MCC, already holding the winning rule, or null when no rule covers it. */
    private final Match[] mccMatches = new Match[MCC_COUNT];

    /** Longest pattern first, so the first hit is the winner. */
    private final DescriptionRule[] descriptionRules;

    private final Match uncategorised;

    public CategoryMatcher(List<CategoryRule> rules, int uncategorisedCategoryId) {
        this.uncategorised = new Match(uncategorisedCategoryId, null, MatchedBy.NONE);

        // Widest range first, so narrower ranges overwrite it. For equal widths the lowest id is written last and wins.
        rules.stream()
                .filter(rule -> rule.matchType() == MatchType.MCC)
                .sorted(Comparator.comparingInt((CategoryRule rule) -> rule.mccTo() - rule.mccFrom())
                        .reversed()
                        .thenComparing(
                                Comparator.comparingLong(CategoryRule::id).reversed()))
                .forEach(rule -> {
                    Match match = new Match(rule.categoryId(), rule.id(), MatchedBy.MCC);
                    for (int mcc = rule.mccFrom(); mcc <= rule.mccTo(); mcc++) {
                        mccMatches[mcc] = match;
                    }
                });

        this.descriptionRules = rules.stream()
                .filter(rule -> rule.matchType() != MatchType.MCC)
                .sorted(Comparator.comparingInt(
                                (CategoryRule rule) -> rule.pattern().length())
                        .reversed()
                        .thenComparingLong(CategoryRule::id))
                .map(rule -> new DescriptionRule(
                        rule.pattern().toUpperCase(Locale.ROOT),
                        rule.matchType() == MatchType.DESCRIPTION_STARTS_WITH,
                        new Match(rule.categoryId(), rule.id(), MatchedBy.DESCRIPTION)))
                .toArray(DescriptionRule[]::new);
    }

    /** Either argument can be null or blank. The MCC is expected to be 4 digits and is ignored otherwise. */
    public Match match(String description, String mcc) {
        if (description != null && !description.isBlank()) {
            String text = description.strip().toUpperCase(Locale.ROOT);
            for (DescriptionRule rule : descriptionRules) {
                if (rule.startsWith() ? text.startsWith(rule.pattern()) : text.contains(rule.pattern())) {
                    return rule.match();
                }
            }
        }
        int code = parseMcc(mcc);
        if (code >= 0 && mccMatches[code] != null) {
            return mccMatches[code];
        }
        return uncategorised;
    }

    /** Returns the MCC as a number, or -1 if it isn't exactly 4 digits. */
    private static int parseMcc(String mcc) {
        if (mcc == null || mcc.length() != 4) {
            return -1;
        }
        int code = 0;
        for (int i = 0; i < 4; i++) {
            char digit = mcc.charAt(i);
            if (digit < '0' || digit > '9') {
                return -1;
            }
            code = code * 10 + (digit - '0');
        }
        return code;
    }
}
