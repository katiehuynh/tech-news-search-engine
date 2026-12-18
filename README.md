# Tech News Search Engine: Web UI (Spring Boot, Option B)

> Originally developed as a group project for CIT 5940 at
> [npfinn/CIT5940-Group-Project](https://github.com/npfinn/CIT5940-Group-Project).
> This is my personal copy. I built the Spring Boot web app and REST API on top of the team's search engine.

A web interface and REST API for our CIT 5940 Tech News Search Engine. The web app reuses the
command-line project's data, processor and logging tiers unchanged: Spring Boot wires them
together with dependency injection, a REST controller exposes them as JSON, and a static
HTML/CSS/JS page calls the API.

## Features

| Feature | Where in the UI | Endpoint |
|---|---|---|
| Keyword search (AND, case-insensitive, "No articles found.") | **Keyword search** tab | `GET /api/news/search?query=` |
| Autocomplete (up to 10 words, as you type) | Keyword search box | `GET /api/news/autocomplete?prefix=` |
| Top N topics for a month (`YYYY-MM`, default 10) | **Top topics** tab | `GET /api/news/topics/top?period=&n=` |
| Topic popularity trend (`YYYY-MM` range, inclusive) | **Topic trend** tab | `GET /api/news/topics/{topic}/trends?startPeriod=&endPeriod=` |
| Date range search (`YYYY-MM-DD`, inclusive, oldest first) | **Date range** tab | `GET /api/news/search/date-range?startDate=&endDate=` |
| Article details | Click any result | `GET /api/news/articles/{id}` |
| Data statistics | **Stats** tab | `GET /api/news/stats` |
| Health check ("hello world") | Header status dot | `GET /api/news/status` |

## Requirements

- Java 21 or newer (`java -version`)
- Maven 3.6 or newer (`mvn -version`)

Maven downloads Spring Boot, Jackson and OpenCSV automatically the first time you build.

## Run it

From the project root (the folder containing `pom.xml`):

```bash
mvn spring-boot:run
```

When the console shows `Web UI is ready at http://localhost:8080`, open
**http://localhost:8080** in a browser. Stop the server with `Ctrl+C`.

The app must be started from the project root so that it finds `data/`.

### Configuration

Settings live in `src/main/resources/application.properties` and can be overridden on the command line:

| Property | Default | Meaning |
|---|---|---|
| `server.port` | `8080` | Web server port |
| `app.data.file` | `data/sample_all_articles_filtered_100.csv` | Articles to load (`.csv` or `.json`) |
| `app.log.file` | `tech_news_search.log` | Log file written by `AppLogger` |
| `app.cors.allowed-origins` | localhost dev ports | Origins allowed to call `/api/**` |

For example, to load a different file on another port:

```bash
mvn spring-boot:run -Dspring-boot.run.arguments="--app.data.file=data/articles_small.json --server.port=9090"
```

If you change the port and open the page from a separate dev server rather than from Spring, update `DEV_SERVER_PORTS` / the fallback URL at the top of `static/app.js`.

### Run the tests

```bash
mvn test
```

There are 168 tests: the original CLI suite (repository, parsers, validator, service, console UI,
logger) plus `NewsSearchControllerTest`, which uses MockMvc to test every endpoint against the
sample data, including error status codes and CORS.

## Architecture

```
src/main/java/edu/upenn/cit5940/
├── WebApplication.java            Spring Boot entry point
├── Main.java                      Original console entry point (still works)
├── config/
│   ├── AppConfig.java             Builds AppLogger -> ArticleRepository -> SearchEngineService as beans
│   └── WebConfig.java             CORS for /api/**
├── ui/
│   ├── NewsSearchController.java  REST endpoints (presentation tier, web)
│   ├── ConsoleUI.java             Console menu (presentation tier, CLI)
│   └── web/                       JSON DTOs, ApiException, ApiExceptionHandler
├── processor/                     SearchEngineService, InputValidator (shared by both UIs)
├── datamanagement/                Parsers, InvertedIndex, CustomTrie, ArticleDateIndex,
│                                  MonthlyWordCounter, ArticleDataRepository
├── logging/AppLogger.java         File logger (shared by both UIs)
└── common/dto/                    Article, TopTopicInfo

src/main/resources/static/         index.html, styles.css, app.js
```

**No duplicated logic.** The controller only translates HTTP to and from calls on the existing
`SearchEngineService`. Validation (date formats, real calendar dates, start not after end) is
still done by the CLI's `InputValidator`, so the web and console UIs give the same error
messages. Startup loading is shared through `RepositoryBootstrap`, which both `Main` and
`AppConfig` call. The only change to the processor tier is a `getTopTopics(period, n)`
overload; the original one-argument method now delegates to it.

**Logging.** The CLI's `AppLogger` is a Spring bean and is closed on shutdown. Every request is
logged to `tech_news_search.log` in the same format and with the same messages as the console
app (`Search query: "..."`, `Top topics for 2022-07: 10 word(s)`, rejected input as `WARN`, and so on).

**HTTP status codes.** Successful requests return `200` with JSON. Invalid input (a bad date or
month, start after end, a blank query, a missing parameter, or N outside 1 to 100) returns
`400`. An unknown article ID returns `404`. Unexpected failures return `500`. Every error has
the same body shape:

```json
{ "status": 400, "error": "Bad Request",
  "message": "Error: Invalid date provided. Please use the YYYY-MM-DD format with valid values." }
```

**CORS.** The page served by Spring at `:8080` is same-origin. `WebConfig` also allows GET
requests from common dev-server origins, such as VS Code Live Server (`:5500`) and the IntelliJ
preview (`:63342`). Requests from any other origin are rejected with `403`.

**Frontend.** Plain HTML, CSS and JavaScript with no build step. It is responsive down to
phone width. While a request runs the page shows a spinner and disables the submit button.
Invalid fields are highlighted and the server's error message is shown. Autocomplete supports
the keyboard (↑ ↓ Enter Tab Esc) and completes the word you are currently typing, so you can
build multi-keyword queries. Date fields accept typed `YYYY-MM-DD` or a value picked from the
calendar button.

## API examples

```bash
curl "http://localhost:8080/api/news/search?query=bitcoin%20hackers"
# {"query":"bitcoin hackers","count":1,"results":[{"id":"7122001823","title":"Justice Department Seizes $500,000 From North Korean Hackers","date":"2022-07-20","source":"..."}]}

curl "http://localhost:8080/api/news/autocomplete?prefix=bit"
# {"prefix":"bit","suggestions":["bit","bitcoin"]}

curl "http://localhost:8080/api/news/topics/top?period=2022-07&n=3"
# {"period":"2022-07","n":3,"topics":[{"topicName":"game","mentionCount":9},...]}

curl "http://localhost:8080/api/news/topics/bitcoin/trends?startPeriod=2022-06&endPeriod=2022-08"
# {"topic":"bitcoin","startPeriod":"2022-06","endPeriod":"2022-08","total":3,
#  "trend":[{"period":"2022-06","count":0},{"period":"2022-07","count":3},{"period":"2022-08","count":0}]}

curl "http://localhost:8080/api/news/search/date-range?startDate=2022-07-01&endDate=2022-07-31"
curl "http://localhost:8080/api/news/articles/7122001823"
curl "http://localhost:8080/api/news/stats"
# {"totalArticles":100,"earliestDate":"2020-01-15","latestDate":"2025-05-24"}
```

## Demo inputs (sample data)

| Try | Input | Expected |
|---|---|---|
| Search | `bitcoin`, then `BITCOIN hackers` | 2 results, then 1 |
| No results | `zzzqqq` | "No articles found." |
| Autocomplete | type `north ko` | korea, korean, … |
| Date range | `2022-07-01` to `2022-07-31` | 2 titles, oldest first |
| Date range error | `2022-02-30`, or start after end | Invalid date error |
| Top topics | `2022-07` | game, dark, korean, north, … |
| Top topics error | `2022-13` | Invalid date error |
| Trend | `bitcoin`, `2022-01` to `2022-12` | 12 months, 3 mentions in 2022-07 |
| Details / stats | click any title / Stats tab | Full article / 100 articles, 2020-01-15 to 2025-05-24 |

## Troubleshooting

- **Port 8080 already in use**: stop the other process, or run with `--server.port=9090` as shown above.
- **"Could not load article data"** at startup: run from the project root, or check `app.data.file`.
- **"Cannot reach the server"** in the UI: the backend isn't running, or the page was opened from an origin not listed in `app.cors.allowed-origins`.
