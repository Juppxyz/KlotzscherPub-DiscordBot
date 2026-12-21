package xyz.jupp.discord.tasks;

import net.dv8tion.jda.api.entities.MessageEmbed;
import org.junit.jupiter.api.Test;
import xyz.jupp.discord.utils.RssReader.FeedItem;

import java.time.ZoneOffset;
import java.time.ZonedDateTime;

import static org.junit.jupiter.api.Assertions.*;

class RssFeedTaskTest {

    private static final ZonedDateTime PUBLISHED = ZonedDateTime.of(2026, 12, 8, 18, 50, 0, 0, ZoneOffset.ofHours(1));

    @Test
    void embedCarriesLinkAsUrlForDuplicateDetection() {
        FeedItem item = new FeedItem("Titel", "Teaser", "https://example.org/a.html", PUBLISHED, "https://example.org/b.jpg");
        MessageEmbed embed = RssFeedTask.toEmbed(item);
        assertEquals("https://example.org/a.html", embed.getUrl());
        assertEquals("Titel", embed.getTitle());
        assertNotNull(embed.getThumbnail());
        assertEquals("08.12.2026, 18:50 Uhr", embed.getFooter().getText());
        assertTrue(embed.getDescription().contains("[Zum Artikel](https://example.org/a.html)"));
    }

    @Test
    void overlongTextsAreShortenedInsteadOfFailing() {
        FeedItem item = new FeedItem("T".repeat(500), "D".repeat(10_000), "https://example.org/a.html", PUBLISHED, null);
        MessageEmbed embed = RssFeedTask.toEmbed(item);
        assertEquals(MessageEmbed.TITLE_MAX_LENGTH, embed.getTitle().length());
        assertTrue(embed.getDescription().length() <= MessageEmbed.DESCRIPTION_MAX_LENGTH);
        assertNull(embed.getThumbnail());
    }
}
