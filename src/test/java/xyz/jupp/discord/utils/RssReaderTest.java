package xyz.jupp.discord.utils;

import org.junit.jupiter.api.Test;
import xyz.jupp.discord.utils.RssReader.FeedItem;

import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RssReaderTest {

    /** Aufbau wie beim aktuellen Feed der Sächsischen Zeitung (Bild in media:content, Texte in CDATA). */
    private static final String FEED = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss xmlns:media="http://search.yahoo.com/mrss/" xmlns:dc="http://purl.org/dc/elements/1.1/" version="2.0">
              <channel>
                <title><![CDATA[SZ]]></title>
                <link>https://www.saechsische.de</link>
                <item>
                  <title><![CDATA[Erster Artikel]]></title>
                  <link>https://example.org/artikel-1.html</link>
                  <guid isPermaLink="true">https://example.org/artikel-1.html</guid>
                  <dc:creator><![CDATA[Jemand]]></dc:creator>
                  <description><![CDATA[Ein <b>kurzer</b> Teaser &amp; mehr.]]></description>
                  <pubDate>Tue, 08 Dec 2026 18:50:43 +0100</pubDate>
                  <media:content type="image/jpeg" url="https://example.org/bild.jpg?a=1&amp;b=2">
                    <media:description type="plain"><![CDATA[Bildbeschreibung]]></media:description>
                  </media:content>
                </item>
                <item>
                  <title>Altes Format</title>
                  <link>https://example.org/artikel-2.html</link>
                  <description>Ohne CDATA</description>
                  <pubDate>Tue, 08 Dec 2026 09:05:00 +0100</pubDate>
                  <enclosure url="https://example.org/alt.jpg" type="image/jpeg" length="1"/>
                </item>
                <item>
                  <title>Ohne Bild</title>
                  <link>https://example.org/artikel-3.html</link>
                  <pubDate>Mon, 07 Dec 2026 23:59:59 +0100</pubDate>
                </item>
                <item>
                  <title>Kaputtes Datum</title>
                  <link>https://example.org/artikel-4.html</link>
                  <pubDate>gestern</pubDate>
                </item>
                <item>
                  <title>Ohne Link</title>
                  <pubDate>Tue, 08 Dec 2026 10:00:00 +0100</pubDate>
                </item>
              </channel>
            </rss>
            """;

    @Test
    void parsesItemsLikeTheCurrentFeed() {
        List<FeedItem> items = RssReader.parse(FEED);
        assertEquals(3, items.size(), "Einträge ohne Datum oder Link werden übersprungen");

        FeedItem first = items.get(0);
        assertEquals("Erster Artikel", first.title());
        assertEquals("https://example.org/artikel-1.html", first.link(), "im HTML-Modus wäre der Link leer");
        assertEquals("Ein kurzer Teaser & mehr.", first.description());
        assertEquals("https://example.org/bild.jpg?a=1&b=2", first.imageUrl());
        assertEquals(ZonedDateTime.of(2026, 12, 8, 18, 50, 43, 0, ZoneOffset.ofHours(1)).toInstant(),
                first.published().toInstant());
    }

    @Test
    void fallsBackToEnclosureAndAllowsMissingImage() {
        List<FeedItem> items = RssReader.parse(FEED);
        assertEquals("https://example.org/alt.jpg", items.get(1).imageUrl());
        assertEquals("Ohne CDATA", items.get(1).description());
        assertNull(items.get(2).imageUrl());
        assertEquals("", items.get(2).description());
    }

    @Test
    void emptyOrBrokenFeedGivesNoItems() {
        assertTrue(RssReader.parse("").isEmpty());
        assertTrue(RssReader.parse("<html><body>404</body></html>").isEmpty());
    }
}
