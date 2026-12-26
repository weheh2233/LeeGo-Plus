package com.leego.mapper;

import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlatformPriceMapperTest {

    @Test
    void batchStatementsRenderForPageAndBothBudgetModes() {
        Configuration configuration = new Configuration();
        configuration.addMapper(PlatformPriceMapper.class);
        String mapper = PlatformPriceMapper.class.getName() + ".";
        Map<String, Object> withBudget = Map.of(
                "productIds", List.of(7L, 8L), "includeMinPrice", true);
        Map<String, Object> withoutBudget = Map.of(
                "productIds", List.of(7L, 8L), "includeMinPrice", false);

        String priced = configuration.getMappedStatement(mapper + "selectAvailableStatsByProductIds")
                .getBoundSql(withBudget).getSql();
        String unpriced = configuration.getMappedStatement(mapper + "selectAvailableStatsByProductIds")
                .getBoundSql(withoutBudget).getSql();
        String page = configuration.getMappedStatement(mapper + "selectAvailableByProductIds")
                .getBoundSql(withoutBudget).getSql();

        assertTrue(priced.contains("MIN(price) AS min_price"));
        assertFalse(unpriced.contains("MIN(price)"));
        assertTrue(unpriced.contains("NULL AS min_price"));
        assertTrue(page.contains("pp.is_available = 1 AND pp.product_id IN"));
        assertTrue(page.contains("ORDER BY pp.product_id, pp.price ASC"));
    }
}
