package com.bankhanande.mytransactionapi.transaction.dto;

import com.bankhanande.mytransactionapi.category.dto.CategoryRuleDto;
import com.bankhanande.mytransactionapi.category.service.CategoryMatcher.MatchedBy;

/**
 * Why a transaction has its category.
 * @param matchedBy what the category was matched by: the description, the merchant category code, or nothing
 * @param rule the rule that matched, or null
 * @param explanation the reason in words
 */
public record CategorisationDto(MatchedBy matchedBy, CategoryRuleDto rule, String explanation) {}
