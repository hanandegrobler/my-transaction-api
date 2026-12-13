package com.bankhanande.mytransactionapi.category.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.bankhanande.mytransactionapi.category.model.CategoryRule;
import com.bankhanande.mytransactionapi.category.model.MatchType;
import com.bankhanande.mytransactionapi.category.service.CategoryMatcher.Match;
import com.bankhanande.mytransactionapi.category.service.CategoryMatcher.MatchedBy;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Plain unit tests: no Spring and no database. Category ids and rule ids are made up. */
class CategoryMatcherTests {

    private static final int GROCERIES = 21;

    private static final int TRANSPORT = 22;

    private static final int EATING_OUT = 23;

    private static final int ENTERTAINMENT = 24;

    private static final int TRAVEL = 25;

    private static final int SHOPPING = 20;

    private static final int UNCATEGORISED = 99;

    private final CategoryMatcher matcher = new CategoryMatcher(
            List.of(
                    mcc(1, SHOPPING, 5400, 5499),
                    mcc(2, GROCERIES, 5411, 5411),
                    mcc(3, TRANSPORT, 4121, 4121),
                    startsWith(4, TRANSPORT, "UBER"),
                    contains(5, EATING_OUT, "UBER EATS"),
                    startsWith(6, GROCERIES, "CHECKERS"),
                    contains(7, ENTERTAINMENT, "NETFLIX"),
                    mcc(8, TRAVEL, 3000, 3299),
                    // Two ranges of the same width that overlap: the lower id wins
                    mcc(11, 30, 5420, 5430),
                    mcc(12, 31, 5425, 5435)),
            UNCATEGORISED);

    @Test
    void theNarrowestMccRangeWins() {
        // 5411 is in the wide range (5400-5499, shopping) and has its own rule (groceries)
        assertMatch(matcher.match(null, "5411"), GROCERIES, 2L, MatchedBy.MCC);
        assertMatch(matcher.match(null, "5412"), SHOPPING, 1L, MatchedBy.MCC);
    }

    @Test
    void anMccRangeIncludesBothEnds() {
        assertMatch(matcher.match(null, "3000"), TRAVEL, 8L, MatchedBy.MCC);
        assertMatch(matcher.match(null, "3299"), TRAVEL, 8L, MatchedBy.MCC);
        assertMatch(matcher.match(null, "2999"), UNCATEGORISED, null, MatchedBy.NONE);
        assertMatch(matcher.match(null, "3300"), UNCATEGORISED, null, MatchedBy.NONE);
    }

    @Test
    void whenRangesAreTheSameWidthTheLowerRuleIdWins() {
        assertMatch(matcher.match(null, "5427"), 30, 11L, MatchedBy.MCC);
        assertMatch(matcher.match(null, "5432"), 31, 12L, MatchedBy.MCC);
    }

    @Test
    void anMccWithoutARuleIsUncategorised() {
        assertMatch(matcher.match(null, "9999"), UNCATEGORISED, null, MatchedBy.NONE);
        assertMatch(matcher.match(null, "0000"), UNCATEGORISED, null, MatchedBy.NONE);
    }

    @Test
    void aDescriptionRuleBeatsAnMccRule() {
        // Uber Eats is registered with the taxi MCC, but the description says what it really is
        assertMatch(matcher.match("Uber Eats Sandton", "4121"), EATING_OUT, 5L, MatchedBy.DESCRIPTION);
    }

    @Test
    void theLongestMatchingDescriptionPatternWins() {
        // Both "UBER" (starts with) and "UBER EATS" (contains) match
        assertMatch(matcher.match("UBER EATS 0042", null), EATING_OUT, 5L, MatchedBy.DESCRIPTION);
        assertMatch(matcher.match("Uber trip Sandton", null), TRANSPORT, 4L, MatchedBy.DESCRIPTION);
    }

    @Test
    void startsWithOnlyMatchesTheBeginning() {
        assertMatch(matcher.match("Checkers Sandton", null), GROCERIES, 6L, MatchedBy.DESCRIPTION);
        assertMatch(matcher.match("POS purchase Checkers Sandton", null), UNCATEGORISED, null, MatchedBy.NONE);
    }

    @Test
    void containsMatchesAnywhere() {
        assertMatch(matcher.match("Debit order NETFLIX.COM", null), ENTERTAINMENT, 7L, MatchedBy.DESCRIPTION);
    }

    @Test
    void descriptionMatchingIgnoresCaseAndSurroundingSpaces() {
        assertMatch(matcher.match("  netflix.com  ", null), ENTERTAINMENT, 7L, MatchedBy.DESCRIPTION);
        assertMatch(matcher.match("  checkers sandton", null), GROCERIES, 6L, MatchedBy.DESCRIPTION);
    }

    @Test
    void aDescriptionWithoutAMatchFallsBackToTheMcc() {
        assertMatch(matcher.match("Corner shop", "5411"), GROCERIES, 2L, MatchedBy.MCC);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void aMissingDescriptionIsFine(String description) {
        assertMatch(matcher.match(description, "4121"), TRANSPORT, 3L, MatchedBy.MCC);
        assertMatch(matcher.match(description, null), UNCATEGORISED, null, MatchedBy.NONE);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "54", "54111", "abcd", "54 1", "-411"})
    void anMccThatIsNotFourDigitsIsIgnored(String mcc) {
        assertMatch(matcher.match("Corner shop", mcc), UNCATEGORISED, null, MatchedBy.NONE);
    }

    @Test
    void theMetricTagIsLowerCase() {
        assertThat(MatchedBy.DESCRIPTION.tag()).isEqualTo("description");
        assertThat(MatchedBy.MCC.tag()).isEqualTo("mcc");
        assertThat(MatchedBy.NONE.tag()).isEqualTo("none");
    }

    private static void assertMatch(Match match, int categoryId, Long ruleId, MatchedBy matchedBy) {
        assertThat(match).isEqualTo(new Match(categoryId, ruleId, matchedBy));
    }

    private static CategoryRule mcc(long id, int categoryId, int from, int to) {
        return new CategoryRule(id, categoryId, MatchType.MCC, from, to, null);
    }

    private static CategoryRule startsWith(long id, int categoryId, String pattern) {
        return new CategoryRule(id, categoryId, MatchType.DESCRIPTION_STARTS_WITH, null, null, pattern);
    }

    private static CategoryRule contains(long id, int categoryId, String pattern) {
        return new CategoryRule(id, categoryId, MatchType.DESCRIPTION_CONTAINS, null, null, pattern);
    }
}
