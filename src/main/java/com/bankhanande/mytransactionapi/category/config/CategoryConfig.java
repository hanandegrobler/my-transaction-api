package com.bankhanande.mytransactionapi.category.config;

import com.bankhanande.mytransactionapi.category.model.CategoryRule;
import com.bankhanande.mytransactionapi.category.repository.CategoryRuleRepository;
import com.bankhanande.mytransactionapi.category.service.CategoryMatcher;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;
import org.springframework.jdbc.core.simple.JdbcClient;

@Configuration
public class CategoryConfig {

    private static final Logger log = LoggerFactory.getLogger(CategoryConfig.class);

    /**
     * Reads the category rules once, when the app starts. The migration has to run first, so the rules and categories
     * exist.
     */
    @Bean
    @DependsOn("flywayInitializer")
    CategoryMatcher categoryMatcher(CategoryRuleRepository ruleRepository, JdbcClient jdbc) {
        List<CategoryRule> rules = ruleRepository.findAll();
        int uncategorisedId = jdbc.sql("SELECT id FROM categories WHERE code = 'UNCATEGORISED'")
                .query(Integer.class)
                .single();
        log.info("Loaded {} category rules", rules.size());
        return new CategoryMatcher(rules, uncategorisedId);
    }
}
