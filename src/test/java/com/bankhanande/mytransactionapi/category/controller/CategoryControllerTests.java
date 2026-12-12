package com.bankhanande.mytransactionapi.category.controller;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bankhanande.mytransactionapi.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class CategoryControllerTests {

    @Autowired
    MockMvc mvc;

    @Test
    void listsTheCategoriesByName() throws Exception {
        mvc.perform(get("/api/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Cash withdrawals"))
                .andExpect(jsonPath("$[*].code").value(hasItem("GROCERIES")))
                .andExpect(jsonPath("$[*].code").value(hasItem("UNCATEGORISED")))
                .andExpect(jsonPath("$[?(@.code == 'GROCERIES')].name").value(hasItem("Groceries")));
    }
}
