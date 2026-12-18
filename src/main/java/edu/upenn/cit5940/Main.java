/*
Nicholas Finneran
Katie Huynh

khuynh8@engineering.upenn.edu
npfinn@engineering.upenn.edu

*/

package edu.upenn.cit5940;

import edu.upenn.cit5940.datamanagement.ArticleLoader;
import edu.upenn.cit5940.datamanagement.ArticleRepository;
import edu.upenn.cit5940.datamanagement.RepositoryBootstrap;

import edu.upenn.cit5940.common.dto.Article;
import edu.upenn.cit5940.logging.AppLogger;
import edu.upenn.cit5940.processor.SearchEngineService;
import edu.upenn.cit5940.ui.ConsoleUI;
import java.io.IOException;
import java.io.File;
import java.util.List;

/**
 * Program entry point and composition root.
 *
 * Per the n-tier rules, all dependencies are created here and passed down
 * through constructors: repository (data tier) -> service (processor tier)
 * -> console UI (presentation tier). No tier creates the tier below it.
 *
 * Usage: java Main [dataFile] [logFile]
 *   dataFile  optional, defaults to data/articles.csv
 *   logFile   optional, defaults to tech_news_search.log
 */
public class Main {
    // data file used when no first argument is given
    private static final String DEFAULT_DATA_FILE = "data/articles.csv";
    // log file used when no second argument is given
    private static final String DEFAULT_LOG_FILE = "tech_news_search.log";

    public static void main(String[] args) {
        // 1. Parse optional command-line arguments (data file, then log file)
        String dataPath = args.length > 0 ? args[0] : findDefaultDataFile();
        String logPath = args.length > 1 ? args[1] : DEFAULT_LOG_FILE;

        // 2. Configure the global logger first so every later step can log
        AppLogger.init(logPath);
        AppLogger.getInstance().info("Application starting");

        // print the first startup lines now, so they show even if loading fails
        ConsoleUI.printBanner(System.out, dataPath);

        // 3. Build the data tier: load and index the articles from dataPath
        ArticleRepository repository;
        
        try {
        	ArticleLoader articleLoader = new ArticleLoader();
            
            List<Article> articles = articleLoader.load(dataPath);

            // Zero valid articles is a fatal startup error: tell the user and exit (code 0)
            // without showing the menu, like an unreadable file.
            if (articles.isEmpty()) {
                AppLogger.getInstance().error("No valid articles found in " + dataPath);
                System.out.println("Error: No valid articles could be loaded from " + dataPath
                        + " (every record was missing an essential field or had an invalid date; see the log). Exiting.");
                AppLogger.getInstance().close();
                return;
            }

            // stop words live in the execution directory or its data subfolder; if the list
            // is missing we warn and carry on without it rather than refusing to start
            repository = RepositoryBootstrap.buildRepository(articles);
            
        }  catch (IOException | RuntimeException e) {
        	
        	//Stop before opening the menu if either file couldnt load
            AppLogger.getInstance().error("Could not load article data", e);
            System.out.println("Error: Could not load article data from " + dataPath + ": "
                    + e.getClass().getSimpleName() + ": " + e.getMessage());
            AppLogger.getInstance().close();
        	
        	return;
        }
        
        
        
        
        
        
        AppLogger.getInstance().info("Loaded " + repository.getTotalArticleCount()
                + " articles from " + dataPath);

        // 4. Build the processor tier on top of the repository (dependency injection).
        SearchEngineService service = new SearchEngineService(repository);
        // 5. Build the presentation tier, print startup messages, then hand control to the menu loop.
        ConsoleUI ui = new ConsoleUI(service, System.in, System.out);
        ui.showLoadComplete();
        ui.run();
    }

    // default data file: articles.csv in the execution directory or its data subfolder
    private static String findDefaultDataFile() {
        for (String path : new String[] {"articles.csv", DEFAULT_DATA_FILE}) {
            if (new File(path).isFile()) {
                return path;
            }
        }
        return DEFAULT_DATA_FILE; // not found: the normal "could not load" error explains it
    }
}
