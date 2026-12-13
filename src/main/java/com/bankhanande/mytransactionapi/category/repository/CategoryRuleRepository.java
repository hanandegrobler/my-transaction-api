package com.bankhanande.mytransactionapi.category.repository;

import com.bankhanande.mytransactionapi.category.model.CategoryRule;
import com.bankhanande.mytransactionapi.category.model.MatchType;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Reads category rules from the category_rules table. Rules are plain records, not JPA entities. */
@Repository
public class CategoryRuleRepository {

    private static final String SELECT =
            "SELECT id, category_id, match_type, mcc_from, mcc_to, pattern FROM category_rules";

    private final JdbcClient jdbc;

    public CategoryRuleRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<CategoryRule> findAll() {
        return jdbc.sql(SELECT).query(CategoryRuleRepository::map).list();
    }

    public Optional<CategoryRule> findById(long id) {
        return jdbc.sql(SELECT + " WHERE id = ?")
                .param(id)
                .query(CategoryRuleRepository::map)
                .optional();
    }

    private static CategoryRule map(ResultSet rs, int rowNum) throws SQLException {
        return new CategoryRule(
                rs.getLong("id"),
                rs.getInt("category_id"),
                MatchType.valueOf(rs.getString("match_type")),
                (Integer) rs.getObject("mcc_from"),
                (Integer) rs.getObject("mcc_to"),
                rs.getString("pattern"));
    }
}
