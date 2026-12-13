package com.bankhanande.mytransactionapi.transaction.controller;

import static com.bankhanande.mytransactionapi.api.RequestParams.badRequest;
import static com.bankhanande.mytransactionapi.api.RequestParams.enumValue;

import com.bankhanande.mytransactionapi.api.ApiProperties;
import com.bankhanande.mytransactionapi.api.PageResponse;
import com.bankhanande.mytransactionapi.api.Period;
import com.bankhanande.mytransactionapi.category.dto.CategoryRuleDto;
import com.bankhanande.mytransactionapi.category.model.Category;
import com.bankhanande.mytransactionapi.category.model.MatchType;
import com.bankhanande.mytransactionapi.category.repository.CategoryRepository;
import com.bankhanande.mytransactionapi.category.repository.CategoryRuleRepository;
import com.bankhanande.mytransactionapi.category.service.CategoryMatcher.MatchedBy;
import com.bankhanande.mytransactionapi.security.Callers;
import com.bankhanande.mytransactionapi.transaction.dto.CategorisationDto;
import com.bankhanande.mytransactionapi.transaction.dto.TransactionDetailsDto;
import com.bankhanande.mytransactionapi.transaction.dto.TransactionDto;
import com.bankhanande.mytransactionapi.transaction.model.Transaction;
import com.bankhanande.mytransactionapi.transaction.model.TransactionType;
import com.bankhanande.mytransactionapi.transaction.repository.TransactionFilter;
import com.bankhanande.mytransactionapi.transaction.repository.TransactionRepository;
import com.bankhanande.mytransactionapi.transaction.repository.TransactionSpecifications;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Locale;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
public class TransactionController {

    /** What the transaction list can be sorted by. Ties are broken by id, so paging is stable. */
    enum SortBy {
        DATE("transactionDate"),
        AMOUNT("amount");

        private final String property;

        SortBy(String property) {
            this.property = property;
        }
    }

    private final TransactionRepository repository;

    private final CategoryRepository categories;

    private final CategoryRuleRepository rules;

    private final ApiProperties api;

    public TransactionController(
            TransactionRepository repository,
            CategoryRepository categories,
            CategoryRuleRepository rules,
            ApiProperties api) {
        this.repository = repository;
        this.categories = categories;
        this.rules = rules;
        this.api = api;
    }

    /**
     * A client's transactions, one page at a time, newest first unless sort and direction say otherwise. All filters
     * are optional and are combined with AND. Dates are whole days in the API's time zone, both inclusive.
     */
    @PreAuthorize("@clientAccess.canRead(authentication, #clientId)")
    @GetMapping("/clients/{clientId}/transactions")
    public PageResponse<TransactionDto> findByClient(
            @PathVariable @Min(10_000_000) @Max(99_999_999) Integer clientId,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) @Pattern(regexp = "[A-Za-z]{3}") String currency,
            @RequestParam(required = false) @Size(min = 1, max = 50) String source,
            @RequestParam(required = false) @Size(min = 1, max = 30) String category,
            @RequestParam(required = false) @Positive BigDecimal minAmount,
            @RequestParam(required = false) @Positive BigDecimal maxAmount,
            @RequestParam(required = false) @Size(min = 2, max = 100) String q,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(required = false) @Min(1) Integer size,
            @RequestParam(defaultValue = "date") String sort,
            @RequestParam(defaultValue = "desc") String direction) {
        Period period = Period.optional(from, to, api.timeZone());
        if (minAmount != null && maxAmount != null && minAmount.compareTo(maxAmount) > 0) {
            throw badRequest("'minAmount' must not be more than 'maxAmount'");
        }
        int pageSize = (size != null) ? size : api.defaultPageSize();
        if (pageSize > api.maxPageSize()) {
            throw badRequest("'size' must be at most " + api.maxPageSize());
        }
        TransactionFilter filter = new TransactionFilter(
                clientId,
                period.start(),
                period.end(),
                enumValue(TransactionType.class, "type", type),
                upper(currency),
                upper(source),
                (category != null) ? categoryId(category) : null,
                minAmount,
                maxAmount,
                (q != null) ? q.strip() : null);
        Sort.Direction order = enumValue(Sort.Direction.class, "direction", direction);
        String property = enumValue(SortBy.class, "sort", sort).property;
        PageRequest pageRequest = PageRequest.of(page, pageSize, Sort.by(order, property, "id"));
        return PageResponse.of(
                repository.findAll(TransactionSpecifications.matching(filter), pageRequest), TransactionDto::from);
    }

    /** One transaction, with the rule that chose its category and why. */
    // Which client the transaction belongs to is only known once it is loaded: the method checks that itself
    @PreAuthorize("hasAnyRole('CUSTOMER', 'SUPPORT')")
    @GetMapping("/transactions/{id}")
    public TransactionDetailsDto findById(@PathVariable @Positive Long id, Authentication caller) {
        Transaction transaction = repository
                .findWithCategoryById(id)
                // Another client's transaction looks the same as a missing one, so customers can't learn which ids
                // exist
                .filter(found -> Callers.canRead(caller, found.getClientId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No transaction with id " + id));
        return new TransactionDetailsDto(TransactionDto.from(transaction), categorisation(transaction));
    }

    private CategorisationDto categorisation(Transaction transaction) {
        CategoryRuleDto rule = (transaction.getCategoryRuleId() != null)
                ? rules.findById(transaction.getCategoryRuleId())
                        .map(CategoryRuleDto::from)
                        .orElse(null)
                : null;
        if (rule != null) {
            MatchedBy matchedBy = (rule.matchType() == MatchType.MCC) ? MatchedBy.MCC : MatchedBy.DESCRIPTION;
            return new CategorisationDto(matchedBy, rule, rule.explanation());
        }
        // Deleting a rule sets category_rule_id to null but keeps the category it chose
        String explanation = "UNCATEGORISED".equals(transaction.getCategory().getCode())
                ? "No category rule matched the description or the merchant category code"
                : "The rule that chose this category has since been deleted";
        return new CategorisationDto(MatchedBy.NONE, null, explanation);
    }

    private int categoryId(String code) {
        return categories
                .findByCode(code.strip().toUpperCase(Locale.ROOT))
                .map(Category::getId)
                .orElseThrow(() -> badRequest("Unknown category '" + code + "'. GET /api/categories lists them"));
    }

    private static String upper(String value) {
        return (value != null) ? value.strip().toUpperCase(Locale.ROOT) : null;
    }
}
