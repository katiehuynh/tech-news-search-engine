package edu.upenn.cit5940.ui.web;

import edu.upenn.cit5940.common.dto.Article;
import edu.upenn.cit5940.common.dto.TopTopicInfo;

import java.time.LocalDate;
import java.util.List;

/** JSON shapes returned by the REST API. Records serialize to plain JSON objects. */
public final class ApiDtos {

    private ApiDtos() { }

    /** One row of a result list: enough to show a title and open the details. */
    public record ArticleSummary(String id, String title, LocalDate date, String source) {
        public static ArticleSummary of(Article a) {
            return new ArticleSummary(a.getId(), a.getTitle(), a.getDate(), a.getSource());
        }
    }

    /** Everything we store about one article. */
    public record ArticleDetail(String id, String title, LocalDate date, String source,
                                String url, String body) {
        public static ArticleDetail of(Article a) {
            return new ArticleDetail(a.getId(), a.getTitle(), a.getDate(), a.getSource(),
                    a.getUrl(), a.getBody());
        }
    }

    public record SearchResponse(String query, int count, List<ArticleSummary> results) { }

    public record DateRangeResponse(String startDate, String endDate, int count,
                                    List<ArticleSummary> results) { }

    public record AutocompleteResponse(String prefix, List<String> suggestions) { }

    public record TopTopicsResponse(String period, int n, List<TopTopicInfo> topics) { }

    public record TrendPoint(String period, int count) { }

    public record TopicTrendResponse(String topic, String startPeriod, String endPeriod,
                                     int total, List<TrendPoint> trend) { }

    public record StatsResponse(int totalArticles, LocalDate earliestDate, LocalDate latestDate) { }

    /** Body of every 4xx/5xx response from /api/**. */
    public record ApiError(int status, String error, String message) { }
}
