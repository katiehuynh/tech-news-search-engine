package edu.upenn.cit5940.config;

import edu.upenn.cit5940.common.dto.Article;
import edu.upenn.cit5940.datamanagement.ArticleLoader;
import edu.upenn.cit5940.datamanagement.ArticleRepository;
import edu.upenn.cit5940.datamanagement.RepositoryBootstrap;
import edu.upenn.cit5940.logging.AppLogger;
import edu.upenn.cit5940.processor.SearchEngineService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;
import java.util.List;

/**
 * Composition root for the web app: builds the same objects as the console
 * app's Main (logger -> repository -> service) and exposes them as Spring beans,
 * so the controller receives the service through dependency injection.
 */
@Configuration
public class AppConfig {

    /** The CLI's file logger; closed (flushed) when the application shuts down. */
    @Bean(destroyMethod = "close")
    public AppLogger appLogger(@Value("${app.log.file:tech_news_search.log}") String logPath) {
        AppLogger.init(logPath);
        AppLogger.getInstance().info("Web application starting");
        return AppLogger.getInstance();
    }

    /** Data tier: loads and indexes the articles once at startup. */
    @Bean
    public ArticleRepository articleRepository(AppLogger logger,
                                               @Value("${app.data.file}") String dataPath) {
        try {
            List<Article> articles = new ArticleLoader().load(dataPath);
            if (articles.isEmpty()) {
                logger.error("No valid articles found in " + dataPath);
                throw new IllegalStateException("No valid articles could be loaded from " + dataPath);
            }
            ArticleRepository repository = RepositoryBootstrap.buildRepository(articles);
            logger.info("Loaded " + repository.getTotalArticleCount() + " articles from " + dataPath);
            return repository;
        } catch (IOException | RuntimeException e) {
            logger.error("Could not load article data", e);
            throw new IllegalStateException("Could not load article data from " + dataPath
                    + ": " + e.getMessage(), e);
        }
    }

    /** Processor tier: the same service class the console UI uses. */
    @Bean
    public SearchEngineService searchEngineService(ArticleRepository repository) {
        return new SearchEngineService(repository);
    }
}
