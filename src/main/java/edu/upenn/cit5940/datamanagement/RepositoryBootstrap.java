package edu.upenn.cit5940.datamanagement;

import edu.upenn.cit5940.common.dto.Article;
import edu.upenn.cit5940.logging.AppLogger;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Startup steps shared by the console app (Main) and the web app (AppConfig),
 * so both build the data tier exactly the same way.
 */
public final class RepositoryBootstrap {

    private RepositoryBootstrap() { }

    /**
     * Loads stop_words.txt from the execution directory or its data subfolder.
     * If the file is missing, logs a warning and returns an empty set so the app still starts.
     */
    public static Set<String> loadDefaultStopWords() throws IOException {
        String stopWordsPath = StopWordLoader.findDefaultFile();
        if (stopWordsPath == null) {
            AppLogger.getInstance().warn("stop_words.txt not found in . or data/; continuing without stop words");
            return new HashSet<>();
        }
        Set<String> stopWords = new StopWordLoader().load(stopWordsPath);
        AppLogger.getInstance().info("Loaded " + stopWords.size() + " stop words from " + stopWordsPath);
        return stopWords;
    }

    /** Builds the indexed repository from already-loaded articles. */
    public static ArticleRepository buildRepository(List<Article> articles) throws IOException {
        return new ArticleDataRepository(articles, loadDefaultStopWords());
    }
}
