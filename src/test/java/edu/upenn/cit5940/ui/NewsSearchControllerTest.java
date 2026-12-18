package edu.upenn.cit5940.ui;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** End-to-end API tests against the real 100-article sample file. */
@SpringBootTest(properties = {
        "app.data.file=data/sample_all_articles_filtered_100.csv",
        "app.log.file=target/test-web.log"})
@AutoConfigureMockMvc
class NewsSearchControllerTest {

    private static final String API = "/api/news";

    @Autowired
    private MockMvc mvc;

    @Test
    void statsReportLoadedArticles() throws Exception {
        mvc.perform(get(API + "/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalArticles").value(100))
                .andExpect(jsonPath("$.earliestDate").value("2020-01-15"))
                .andExpect(jsonPath("$.latestDate").value("2025-05-24"));
    }

    @Test
    void searchIsCaseInsensitiveAndUsesAnd() throws Exception {
        mvc.perform(get(API + "/search").param("query", "bitcoin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(2));
        mvc.perform(get(API + "/search").param("query", "BITCOIN Hackers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(1))
                .andExpect(jsonPath("$.results[0].id").value("7122001823"));
    }

    @Test
    void searchWithNoMatchesReturnsEmptyList() throws Exception {
        mvc.perform(get(API + "/search").param("query", "zzzqqqxx"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(0))
                .andExpect(jsonPath("$.results", hasSize(0)));
    }

    @Test
    void blankOrMissingQueryIsBadRequest() throws Exception {
        mvc.perform(get(API + "/search").param("query", "  "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());
        mvc.perform(get(API + "/search")).andExpect(status().isBadRequest());
    }

    @Test
    void autocompleteReturnsAtMostTenWordsWithPrefix() throws Exception {
        mvc.perform(get(API + "/autocomplete").param("prefix", "c"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suggestions", hasSize(10)))
                .andExpect(jsonPath("$.suggestions", everyItem(startsWith("c"))));
    }

    @Test
    void dateRangeIsSortedAndValidated() throws Exception {
        mvc.perform(get(API + "/search/date-range")
                        .param("startDate", "2022-07-01").param("endDate", "2022-07-31"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(2));
        for (String[] bad : new String[][] {
                {"2022-02-30", "2022-07-31"},   // not a real date
                {"2022/07/01", "2022-07-31"},   // wrong format
                {"2022-08-01", "2022-07-31"}}) { // start after end
            mvc.perform(get(API + "/search/date-range").param("startDate", bad[0]).param("endDate", bad[1]))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message", startsWith("Error: Invalid date")));
        }
    }

    @Test
    void articleDetailsAndUnknownId() throws Exception {
        mvc.perform(get(API + "/articles/7122001823"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Justice Department Seizes $500,000 From North Korean Hackers"))
                .andExpect(jsonPath("$.body").exists())
                .andExpect(jsonPath("$.url").exists());
        mvc.perform(get(API + "/articles/does-not-exist")).andExpect(status().isNotFound());
    }

    @Test
    void topTopicsDefaultsToTenAndValidatesPeriod() throws Exception {
        mvc.perform(get(API + "/topics/top").param("period", "2022-07"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.topics", hasSize(lessThanOrEqualTo(10))))
                .andExpect(jsonPath("$.topics[0].topicName").value("game"));
        mvc.perform(get(API + "/topics/top").param("period", "2022-13")).andExpect(status().isBadRequest());
        mvc.perform(get(API + "/topics/top").param("period", "2022-07").param("n", "0"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void topicTrendCoversEveryMonthAndValidatesRange() throws Exception {
        mvc.perform(get(API + "/topics/bitcoin/trends")
                        .param("startPeriod", "2022-01").param("endPeriod", "2022-12"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trend", hasSize(12)))
                .andExpect(jsonPath("$.trend[0].period").value("2022-01"));
        mvc.perform(get(API + "/topics/bitcoin/trends")
                        .param("startPeriod", "2022-12").param("endPeriod", "2022-01"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(API + "/topics/bitcoin/trends")
                        .param("startPeriod", "2022-1").param("endPeriod", "2022-12"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void corsAllowsConfiguredOriginOnly() throws Exception {
        mvc.perform(options(API + "/search").header("Origin", "http://localhost:5500")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5500"));
        mvc.perform(options(API + "/search").header("Origin", "http://evil.example")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isForbidden());
    }
}
