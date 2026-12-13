package com.bankhanande.mytransactionapi.category.model;

/** How a category rule is matched to a transaction. Same values as category_rules.match_type. */
public enum MatchType {

    /** The transaction's merchant category code is in the rule's range. */
    MCC,

    /** The transaction's description starts with the rule's pattern. */
    DESCRIPTION_STARTS_WITH,

    /** The transaction's description contains the rule's pattern. */
    DESCRIPTION_CONTAINS
}
