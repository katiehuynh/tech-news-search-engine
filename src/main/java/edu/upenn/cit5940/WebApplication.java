package edu.upenn.cit5940;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point for the Tech News Search Engine web application.
 *
 * Tiers (same as the console app, wired by Spring instead of Main):
 *   data tier       edu.upenn.cit5940.datamanagement  (ArticleRepository + indexes)
 *   processor tier  edu.upenn.cit5940.processor       (SearchEngineService, InputValidator)
 *   presentation    edu.upenn.cit5940.ui              (NewsSearchController + static index.html)
 * The beans are created in {@link edu.upenn.cit5940.config.AppConfig}.
 */
@SpringBootApplication
public class WebApplication {

    public static void main(String[] args) {
        SpringApplication.run(WebApplication.class, args);
        System.out.println("=== Tech News Search Engine Web UI ===");
        System.out.println("Web UI is ready at http://localhost:8080");
    }
}
