package xyz.jupp.discord.utils;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;

import java.io.IOException;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/** Liest RSS-2.0-Feeds. Immer mit dem XML-Parser: Im HTML-Modus ist {@code <link>} leer. */
public final class RssReader {
    private RssReader() {}

    public record FeedItem(@NotNull String title, @NotNull String description, @NotNull String link,
                           @NotNull ZonedDateTime published, @Nullable String imageUrl) {}

    public static List<FeedItem> fetch(@NotNull String url) throws IOException {
        Document document = Jsoup.connect(url)
                .parser(Parser.xmlParser())
                .timeout(20_000)
                .get();
        return parse(document);
    }

    public static List<FeedItem> parse(@NotNull String xml) {
        return parse(Jsoup.parse(xml, "", Parser.xmlParser()));
    }

    /** Einträge ohne Titel, Link oder lesbares Datum werden übersprungen. */
    static List<FeedItem> parse(@NotNull Document document) {
        List<FeedItem> items = new ArrayList<>();
        for (Element item : document.select("item")) {
            String title = text(item, "title");
            String link = text(item, "link");
            ZonedDateTime published = parseDate(text(item, "pubDate"));
            if (title.isEmpty() || !isHttpUrl(link) || published == null) continue;

            // Beschreibungen können HTML enthalten
            String description = Jsoup.parse(text(item, "description")).text();
            items.add(new FeedItem(title, description, link, published, imageUrl(item)));
        }
        return items;
    }

    @Nullable
    private static String imageUrl(Element item) {
        Element media = item.selectFirst("media|content");
        if (media != null && isHttpUrl(media.attr("url"))) return media.attr("url");
        Element enclosure = item.selectFirst("enclosure");
        if (enclosure != null && isHttpUrl(enclosure.attr("url"))) return enclosure.attr("url");
        return null;
    }

    @Nullable
    static ZonedDateTime parseDate(@NotNull String value) {
        if (value.isEmpty()) return null;
        try {
            return ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static String text(Element parent, String tag) {
        Element element = parent.selectFirst(tag);
        return element == null ? "" : element.text().trim();
    }

    private static boolean isHttpUrl(@Nullable String url) {
        return url != null && (url.startsWith("https://") || url.startsWith("http://"));
    }
}
