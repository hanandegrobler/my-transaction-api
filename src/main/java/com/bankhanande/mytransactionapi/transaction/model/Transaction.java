package com.bankhanande.mytransactionapi.transaction.model;

import com.bankhanande.mytransactionapi.category.model.Category;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "transactions")
public class Transaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotBlank
    @Size(max = 100)
    @Column(nullable = false, unique = true, length = 100)
    private String reference;

    @NotNull
    @Min(10_000_000)
    @Max(99_999_999)
    @Column(name = "client_id", nullable = false)
    private Integer clientId;

    @NotBlank
    @Size(max = 50)
    @Column(nullable = false, length = 50)
    private String source;

    @NotNull
    @Positive
    @Digits(integer = 15, fraction = 4)
    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @NotNull
    @Column(name = "transaction_date", nullable = false)
    private Instant transactionDate;

    @NotNull
    @Pattern(regexp = "[A-Z]{3}")
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency_code", nullable = false, length = 3)
    private String currencyCode;

    @NotNull
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "transaction_type", nullable = false, length = 6)
    private TransactionType transactionType;

    @Size(max = 255)
    @Column(length = 255)
    private String description;

    @Size(max = 100)
    @Column(name = "merchant_reference", length = 100)
    private String merchantReference;

    @Pattern(regexp = "\\d{4}")
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 4)
    private String mcc;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    /** The category rule that chose the category, or null if no rule matched. */
    @Column(name = "category_rule_id")
    private Long categoryRuleId;

    protected Transaction() {}

    public Transaction(
            String reference,
            Integer clientId,
            String source,
            BigDecimal amount,
            Instant transactionDate,
            String currencyCode,
            TransactionType transactionType,
            String description,
            String merchantReference,
            String mcc,
            Category category,
            Long categoryRuleId) {
        this.reference = reference;
        this.clientId = clientId;
        this.source = source;
        this.amount = amount;
        this.transactionDate = transactionDate;
        this.currencyCode = currencyCode;
        this.transactionType = transactionType;
        this.description = description;
        this.merchantReference = merchantReference;
        this.mcc = mcc;
        this.category = category;
        this.categoryRuleId = categoryRuleId;
    }

    public Long getId() {
        return id;
    }

    public String getReference() {
        return reference;
    }

    public Integer getClientId() {
        return clientId;
    }

    public String getSource() {
        return source;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public Instant getTransactionDate() {
        return transactionDate;
    }

    public String getCurrencyCode() {
        return currencyCode;
    }

    public TransactionType getTransactionType() {
        return transactionType;
    }

    public String getDescription() {
        return description;
    }

    public String getMerchantReference() {
        return merchantReference;
    }

    public String getMcc() {
        return mcc;
    }

    public Category getCategory() {
        return category;
    }

    public Long getCategoryRuleId() {
        return categoryRuleId;
    }
}
