package edu.upenn.cit5940.datamanagement;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.MappingIterator;
import com.fasterxml.jackson.databind.ObjectMapper;


import java.util.HashMap; //Hashmap to hold article fields
import java.util.Map;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import edu.upenn.cit5940.common.dto.Article;

import edu.upenn.cit5940.logging.AppLogger;

public class JsonArticleParser implements ArticleParser {

	@Override
	public List<Article> parse(String filePath) throws IOException{

		//Store articles from JSON
		List<Article> articles = new ArrayList<>();

		//Open JSON with Jackson (ObjectMapper lets us read a whole article at once)
		ObjectMapper mapper = new ObjectMapper();

		try (JsonParser parser = mapper.getFactory().createParser(new File(filePath))){

			JsonToken first = parser.nextToken();

			//Check if file is empty
			if (first == null) {
				throw new IOException("JSON file is empty");
			}

			int recordNumber = 0;

			try {

				//Json file usually has an array at the beggining
				if (first == JsonToken.START_ARRAY) {

					//read one article (array element) at a time
					JsonToken token;
					while ((token = parser.nextToken()) != null && token != JsonToken.END_ARRAY) {

						recordNumber++;
						addArticle(parser.readValueAsTree(), recordNumber, filePath, articles);
					}

				} else {

					//No array: could be a wrapper object ({"articles": [...]}), a single article,
					//or one article per line. readValues keeps reading until the end of the file
					MappingIterator<JsonNode> values = mapper.readerFor(JsonNode.class).readValues(parser);

					while (values.hasNextValue()) {

						for (JsonNode record : getRecords(values.nextValue())) {
							recordNumber++;
							addArticle(record, recordNumber, filePath, articles);
						}
					}
				}

			} catch (JsonProcessingException e) {

				//File is broken (bad JSON). If nothing loaded, the whole file can't be read
				if (articles.isEmpty()) {
					throw new IOException("Malformed JSON in " + filePath + ": " + e.getOriginalMessage(), e);
				}

				//Otherwise keep the articles we already read
				AppLogger.getInstance().warn("Stopped reading " + filePath + " after record " + recordNumber + ": malformed JSON. Kept " + articles.size() + " articles");
			}
		}

		return articles;
	}


	//Turns one JSON value into a list of article records
	private static List<JsonNode> getRecords(JsonNode value) throws IOException {

		List<JsonNode> records = new ArrayList<>();

		if (value.isArray()) {

			value.forEach(records::add);

		} else if (value.isObject() && (value.has("uri") || value.has("id") || value.has("title"))) {

			//a single article (or one line of a one-article-per-line file)
			records.add(value);

		} else if (value.isObject()) {

			//wrapper object: look for the array of articles inside it
			JsonNode array = findArticleArray(value);

			if (array == null) {
				throw new IOException("JSON file does not contain an array of articles");
			}
			array.forEach(records::add);

		} else {

			records.add(value); //not an object, addArticle will log and skip it
		}

		return records;
	}


	//Finds the array of articles in a wrapper object. Common names are checked first,
	//and only arrays that hold objects count (so something like "tags": ["x"] is ignored)
	private static JsonNode findArticleArray(JsonNode wrapper) {

		String[] commonNames = {"articles", "data", "results", "items", "records"};

		for (String name : commonNames) {
			JsonNode child = wrapper.get(name);
			if (child != null && holdsObjects(child)) {
				return child;
			}
		}

		for (JsonNode child : wrapper) {

			if (holdsObjects(child)) {
				return child;
			}

			//wrapper inside a wrapper, e.g. {"articles": {"results": [...]}}
			if (child.isObject()) {
				JsonNode found = findArticleArray(child);
				if (found != null) {
					return found;
				}
			}
		}

		return null;
	}


	private static boolean holdsObjects(JsonNode node) {
		return node.isArray() && !node.isEmpty() && node.get(0).isObject();
	}


	//Checks one article and adds it to the list. A problem with one record never stops the load
	private static void addArticle(JsonNode record, int recordNumber, String filePath, List<Article> articles) {

		try {

			//skip anything that isn't an article object
			if (record == null || !record.isObject()) {
				AppLogger.getInstance().warn("Skipping JSON record " + recordNumber + " in " + filePath + ": not an object");
				return;
			}

			Map<String, String> fields = new HashMap<>();

			//save every field as text (field names in lowercase so "Title" and "title" match)
			for (Map.Entry<String, JsonNode> field : record.properties()) {

				fields.put(field.getKey().toLowerCase(), getText(field.getValue()));
			}


			//get the fields we need from each article (other common names are allowed too)
			String id = getField(fields, "uri", "id", "articleid", "article_id");
			String dateText = getField(fields, "date", "datetime", "publishedat", "published_date", "published");
			String title = getField(fields, "title");
			String body = getField(fields, "body", "content", "text");
			String url = getField(fields, "url", "link");
			String source = getField(fields, "source");


			//Skip article if an essential field is missing (ID, title, and date which we need for indexing)
			if (id != null && title != null && dateText != null) {

				//try to convert
				//convert date into localdate format (also allows date-times like 2022-07-08T21:13:00Z)
				try {
					String day = dateText.trim();
					if (day.length() > 10 && (day.charAt(10) == 'T' || day.charAt(10) == ' ')) {
						day = day.substring(0, 10);
					}
					LocalDate date = LocalDate.parse(day);


					//make article object. body, url and source are optional
					Article article = new Article(id, date, title, orEmpty(body), orEmpty(url), orEmpty(source));

					articles.add(article);

				} catch (DateTimeParseException e) {

					//Log the bad date before moving to the next article
					AppLogger.getInstance().warn("Skipping JSON article " + id + " in " + filePath + ": invalid date " + dateText);
				}

			} else {

				//Log which essential field is missing or blank
				String missing = id == null ? "article ID" : title == null ? "title" : "date";
				AppLogger.getInstance().warn("Skipping JSON record " + recordNumber + " (id " + id + ") in " + filePath + ": missing or blank " + missing);
			}

		} catch (RuntimeException e) {

			AppLogger.getInstance().warn("Skipping JSON record " + recordNumber + " in " + filePath + ": " + e);
		}
	}


	//Returns the first of the given fields that has a non-blank value, or null
	private static String getField(Map<String, String> fields, String... names) {

		for (String name : names) {
			String value = fields.get(name);
			if (value != null && !value.isBlank()) {
				return value;
			}
		}
		return null;
	}


	//Turns a JSON value into text. Numbers become text, null stays null,
	//and a source object like {"uri": "x.com", "title": "X"} uses its title
	private static String getText(JsonNode value) {

		if (value == null || value.isNull()) {
			return null;
		}
		if (value.isObject() && value.hasNonNull("title")) {
			return value.get("title").asText();
		}
		if (value.isValueNode()) {
			return value.asText();
		}
		return value.toString();
	}


	private static String orEmpty(String s) {
		return s == null ? "" : s;
	}

	//Quick test for our JSON parser.
    //Can remove this once we have JUnit tests.
    public static void main(String[] args) throws IOException {

        JsonArticleParser parser = new JsonArticleParser();

        //Read our sample JSON file.
        List<Article> articles = parser.parse("data/articles_small.json");

        //Check how many articles were loaded.
        System.out.println("Total articles: " + articles.size());

        //Check the first article.
        if (!articles.isEmpty()) {
            Article first = articles.get(0);

            System.out.println("First ID: " + first.getId());
            System.out.println("First date: " + first.getDate());
            System.out.println("First title: " + first.getTitle());
        }
        //Read the same articles from the CSV file.
        CsvArticleParser csvParser = new CsvArticleParser();
        List<Article> csvArticles = csvParser.parse("data/articles_small.csv");

        //Make sure both files gave us the same articles.
        boolean sameArticles = articles.size() == csvArticles.size();

        if (sameArticles) {
            for (int i = 0; i < articles.size(); i++) {
                Article jsonArticle = articles.get(i);
                Article csvArticle = csvArticles.get(i);

                if (!jsonArticle.getId().equals(csvArticle.getId())
                        || !jsonArticle.getDate().equals(csvArticle.getDate())
                        || !jsonArticle.getTitle().equals(csvArticle.getTitle())
                        || !jsonArticle.getBody().equals(csvArticle.getBody())
                        || !jsonArticle.getUrl().equals(csvArticle.getUrl())
                        || !jsonArticle.getSource().equals(csvArticle.getSource())) {
                    sameArticles = false;
                    break;
                }
            }
        }

        System.out.println("CSV and JSON match: " + sameArticles);
    }
}
