package edu.upenn.cit5940.ui;

import edu.upenn.cit5940.common.dto.Article;
import edu.upenn.cit5940.common.dto.TopTopicInfo;
import edu.upenn.cit5940.logging.AppLogger;
import edu.upenn.cit5940.processor.DatabaseStats;
import edu.upenn.cit5940.processor.InvalidInputException;
import edu.upenn.cit5940.processor.SearchEngineService;
import edu.upenn.cit5940.processor.TopicCount;
import edu.upenn.cit5940.ui.web.ApiDtos.ArticleDetail;
import edu.upenn.cit5940.ui.web.ApiDtos.ArticleSummary;
import edu.upenn.cit5940.ui.web.ApiDtos.AutocompleteResponse;
import edu.upenn.cit5940.ui.web.ApiDtos.DateRangeResponse;
import edu.upenn.cit5940.ui.web.ApiDtos.SearchResponse;
import edu.upenn.cit5940.ui.web.ApiDtos.StatsResponse;
import edu.upenn.cit5940.ui.web.ApiDtos.TopTopicsResponse;
import edu.upenn.cit5940.ui.web.ApiDtos.TopicTrendResponse;
import edu.upenn.cit5940.ui.web.ApiDtos.TrendPoint;
import edu.upenn.cit5940.ui.web.ApiException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;

/**
 * REST presentation tier. Mirrors the console UI's commands; every endpoint
 * delegates to {@link SearchEngineService} (no search logic lives here) and
 * logs the request through the CLI's {@link AppLogger}.
 *
 * Errors are returned as JSON by {@code ApiExceptionHandler}:
 * 400 for invalid input, 404 for an unknown article id.
 */
@RestController
@RequestMapping("/api/news")
public class NewsSearchController {

    private final SearchEngineService service;
    private final AppLogger log;

    public NewsSearchController(SearchEngineService service, AppLogger log) {
        this.service = service;
        this.log = log;
    }

    /** "Hello world" health check. */
    @GetMapping("/status")
    public Map<String, String> status() {
        return Map.of("status", "ok", "message", "Tech News Search Engine API is running");
    }

    @GetMapping("/status/article-count")
    public Map<String, Integer> getArticleCount() {
        return Map.of("totalArticles", service.getArticleCount());
    }

    /** stats command: article count plus earliest/latest publication dates. */
    @GetMapping("/stats")
    public StatsResponse getStats() {
        DatabaseStats stats = service.getStatistics();
        log.info("Statistics requested: " + stats.totalArticles() + " article(s)");
        return new StatsResponse(stats.totalArticles(),
                stats.earliest().orElse(null), stats.latest().orElse(null));
    }

    /** search command: AND, case-insensitive keyword search over titles and bodies. */
    @GetMapping("/search")
    public SearchResponse searchArticles(@RequestParam String query) {
        if (query.isBlank()) {
            throw ApiException.badRequest("Error: Please enter at least one keyword.");
        }
        log.info("Search query: \"" + query + "\"");
        List<Article> results = service.search(query);
        log.info("Search returned " + results.size() + " result(s)");
        return new SearchResponse(query, results.size(), summaries(results));
    }

    /** autocomplete command: up to 10 full words starting with the prefix. */
    @GetMapping("/autocomplete")
    public AutocompleteResponse getAutocompleteSuggestions(@RequestParam String prefix) {
        log.info("Autocomplete prefix: \"" + prefix + "\"");
        List<String> suggestions = service.autocomplete(prefix);
        log.info("Autocomplete returned " + suggestions.size() + " suggestion(s)");
        return new AutocompleteResponse(prefix, suggestions);
    }

    /** articles command: titles published between two dates (inclusive), oldest first. */
    @GetMapping("/search/date-range")
    public DateRangeResponse searchArticlesByDateRange(@RequestParam String startDate,
                                                       @RequestParam String endDate)
            throws InvalidInputException {
        List<Article> results = service.getArticlesByDateRange(startDate, endDate);
        log.info("Articles from " + startDate + " to " + endDate + ": " + results.size() + " result(s)");
        return new DateRangeResponse(startDate.trim(), endDate.trim(), results.size(), summaries(results));
    }

    /** article command: full details of one article. */
    @GetMapping("/articles/{id}")
    public ArticleDetail getArticle(@PathVariable String id) {
        // the 404 is logged by ApiExceptionHandler
        Article article = service.getArticleById(id)
                .orElseThrow(() -> ApiException.notFound("Article not found: " + id));
        log.info("Article lookup: " + id);
        return ArticleDetail.of(article);
    }

    /** topics command: top N words for a month (default 10). */
    @GetMapping("/topics/top")
    public TopTopicsResponse getTopTopics(@RequestParam String period,
                                          @RequestParam(defaultValue = "" + SearchEngineService.TOP_TOPICS) int n)
            throws InvalidInputException {
        List<TopicCount> top = service.getTopTopics(period, n);
        log.info("Top topics for " + period + ": " + top.size() + " word(s)");
        List<TopTopicInfo> topics = top.stream()
                .map(t -> new TopTopicInfo(t.word(), t.count()))
                .toList();
        return new TopTopicsResponse(period.trim(), n, topics);
    }

    /** trends command: monthly frequency of one word over an inclusive month range. */
    @GetMapping("/topics/{topicName}/trends")
    public TopicTrendResponse getTopicTrend(@PathVariable String topicName,
                                            @RequestParam String startPeriod,
                                            @RequestParam String endPeriod)
            throws InvalidInputException {
        String topic = topicName.trim();
        if (topic.isEmpty() || topic.split("\\s+").length > 1) {
            throw ApiException.badRequest("Error: Please enter a single topic word.");
        }
        SortedMap<YearMonth, Integer> counts = service.getTopicTrend(topic, startPeriod, endPeriod);
        List<TrendPoint> trend = counts.entrySet().stream()
                .map(e -> new TrendPoint(e.getKey().toString(), e.getValue()))
                .toList();
        int total = trend.stream().mapToInt(TrendPoint::count).sum();
        log.info("Trend for '" + topic + "' " + startPeriod + " to " + endPeriod
                + ": " + trend.size() + " month(s)");
        return new TopicTrendResponse(topic, startPeriod.trim(), endPeriod.trim(), total, trend);
    }

    private static List<ArticleSummary> summaries(List<Article> articles) {
        return articles.stream().map(ArticleSummary::of).toList();
    }
}
