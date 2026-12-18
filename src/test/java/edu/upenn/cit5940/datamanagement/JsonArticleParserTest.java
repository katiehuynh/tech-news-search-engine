package edu.upenn.cit5940.datamanagement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import edu.upenn.cit5940.common.dto.Article;
import edu.upenn.cit5940.logging.AppLogger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JsonArticleParserTest {

    @TempDir
    Path tempDir;

    private Path log;

    @BeforeEach
    void setUp() {
        log = tempDir.resolve("parser.log");
        AppLogger.init(log.toString());
    }

    @AfterEach
    void tearDown() {
        AppLogger.getInstance().close();
    }

    private List<Article> parse(String json) throws IOException {
        Path f = tempDir.resolve("data.json");
        Files.writeString(f, json);
        return new JsonArticleParser().parse(f.toString());
    }

    /** One complete record with the given id; extra JSON fields can be appended. */
    private static String full(String id, String extra) {
        return "{\"uri\": \"" + id + "\", \"date\": \"2022-07-01\", \"title\": \"T " + id
                + "\", \"body\": \"b\", \"url\": \"u\", \"source\": \"s\"" + extra + "}";
    }

    @Test
    void skipsRecordsMissingRequiredFieldsAndKeepsGoing() throws Exception {
        List<Article> articles = parse("[" + String.join(",",
                full("a1", ""),
                "{\"date\": \"2022-07-02\", \"title\": \"No id\", \"body\": \"b\", \"url\": \"u\", \"source\": \"s\"}",
                "{\"uri\": \"a3\", \"date\": \"2022-07-03\", \"body\": \"no title\", \"url\": \"u\", \"source\": \"s\"}",
                "{\"uri\": \"a4\", \"date\": \"2022-07-04\", \"title\": \"   \", \"body\": \"b\", \"url\": \"u\", \"source\": \"s\"}",
                "{\"uri\": \"\", \"date\": \"2022-07-05\", \"title\": \"Blank id\", \"body\": \"b\", \"url\": \"u\", \"source\": \"s\"}",
                "{\"uri\": \"a6\", \"title\": \"No date\", \"body\": \"b\", \"url\": \"u\", \"source\": \"s\"}",
                "{\"uri\": \"a7\", \"date\": \"2022-02-30\", \"title\": \"Bad date\", \"body\": \"b\", \"url\": \"u\", \"source\": \"s\"}",
                "{\"uri\": \"a8\", \"date\": null, \"title\": \"Null date\", \"body\": \"b\", \"url\": \"u\", \"source\": \"s\"}",
                "{\"uri\": \"a9\", \"date\": \"2022-07-09\", \"title\": \"No body\", \"url\": \"u\", \"source\": \"s\"}",
                full("a10", "")) + "]");
        // body/url/source are optional (spec: essential = article ID, title; date is needed to index)
        assertEquals(List.of("a1", "a9", "a10"), articles.stream().map(Article::getId).toList());
        String logText = Files.readString(log);
        long warnings = logText.lines().filter(l -> l.contains("WARN")).count();
        assertEquals(7, warnings, logText);
    }

    @Test
    void nestedAndNumericValuesAreKept() throws Exception {
        Article a = parse("""
            [{"uri": 12345, "date": "2022-07-01", "title": "T", "body": "b", "url": "u",
              "source": {"uri": "thehill.com", "title": "The Hill"}, "authors": [{"name": "x"}]}]
            """).get(0);
        assertEquals("12345", a.getId());
        assertTrue(a.getSource().contains("The Hill"), a.getSource());
    }

    @Test
    void nonObjectEntriesAreSkipped() throws Exception {
        List<Article> articles = parse("""
            [42, "text", null, [1, 2], {"uri": "a1", "date": "2022-07-01", "title": "T",
              "body": "b", "url": "u", "source": "s"}]
            """);
        assertEquals(1, articles.size());
    }

    @Test
    void emptyArrayGivesNoArticles() throws Exception {
        assertTrue(parse("[]").isEmpty());
    }

    @Test
    void malformedJsonThrowsIOException() throws IOException {
        assertThrows(IOException.class, () -> parse("[{\"uri\": \"a1\", \"title\": "));
        assertThrows(IOException.class, () -> parse(""));
        // a lone object is read as one article; this one has no title or date so nothing loads
        assertEquals(0, parse("{\"uri\": \"a1\"}").size());
    }

    @Test
    void arrayWrappedInObjectIsRead() throws IOException {
        List<Article> a = parse("{\"articles\": {\"results\": [" + full("w1", "") + "," + full("w2", "") + "]}}");
        assertEquals(2, a.size());
        assertEquals("w1", a.get(0).getId());
    }

    @Test
    void dateTimeValuesAreAccepted() throws IOException {
        List<Article> a = parse("[{\"uri\":\"d1\",\"date\":\"2022-07-08T21:13:00Z\",\"title\":\"T\","
                + "\"body\":\"B\",\"url\":\"U\",\"source\":\"S\"}]");
        assertEquals(1, a.size());
        assertEquals("2022-07-08", a.get(0).getDate().toString());
    }

    @Test
    void truncatedFileKeepsArticlesReadSoFar() throws IOException {
        List<Article> a = parse("[" + full("t1", "") + "," + full("t2", "") + ", {\"uri\": \"t3\", \"title\": ");
        assertEquals(2, a.size());
    }

    @Test
    void ndjsonOneObjectPerLineIsRead() throws IOException {
        List<Article> a = parse(full("n1", "") + "\n" + full("n2", "") + "\n" + full("n3", "") + "\n");
        assertEquals(List.of("n1", "n2", "n3"), a.stream().map(Article::getId).toList());
    }

    @Test
    void wrapperPrefersArticleArrayOverOtherArrays() throws IOException {
        // "tags" is an array of strings and comes first; "data" holds the articles
        List<Article> a = parse("{\"tags\": [\"x\", \"y\"], \"meta\": {\"pages\": [{\"n\": 1}]}, "
                + "\"data\": [" + full("d1", ", \"concepts\": [{\"uri\": \"c\"}]") + "," + full("d2", "") + "]}");
        assertEquals(List.of("d1", "d2"), a.stream().map(Article::getId).toList());
    }

    @Test
    void keysAreCaseInsensitiveAndAliasesWork() throws IOException {
        List<Article> a = parse("[{\"ID\": 42, \"publishedAt\": \"2023-05-06T07:08:09.123+02:00\", "
                + "\"Title\": \"T\", \"content\": \"C\", \"link\": \"L\", "
                + "\"source\": {\"uri\": \"x.com\", \"title\": \"X News\"}}]");
        assertEquals(1, a.size());
        Article art = a.get(0);
        assertEquals("42", art.getId());
        assertEquals("2023-05-06", art.getDate().toString());
        assertEquals("C", art.getBody());
        assertEquals("L", art.getUrl());
        assertEquals("X News", art.getSource());
    }

    @Test
    void onlyIdTitleDateAreEssential() throws IOException {
        List<Article> a = parse("[{\"uri\": \"m1\", \"date\": \"2023-01-01\", \"title\": \"T\"}]");
        assertEquals(1, a.size());
        assertEquals("", a.get(0).getBody());
        assertEquals("", a.get(0).getUrl());
        assertEquals("", a.get(0).getSource());
    }
}
