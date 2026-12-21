package xyz.jupp.discord.tasks;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import xyz.jupp.discord.core.KlotzscherPubGuild;
import xyz.jupp.discord.log.LoggerUtil;
import xyz.jupp.discord.utils.RssReader;
import xyz.jupp.discord.utils.RssReader.FeedItem;

import java.awt.*;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static xyz.jupp.discord.utils.TextUtil.shorten;

/** Postet neue Dresden-Artikel der Sächsischen Zeitung in den News-Kanal. */
public final class RssFeedTask {
    private RssFeedTask() {}

    private static final LoggerUtil logger = new LoggerUtil(RssFeedTask.class.getSimpleName());

    // alte Adresse /rss/dresden liefert seit 2026 nur noch 404
    static final String FEED_URL = "https://www.saechsische.de/arc/outboundfeeds/rss/category/lokales/dresden/";
    private static final long NEWS_CHANNEL_ID = 1248950537215283222L;
    private static final Duration MAX_AGE = Duration.ofHours(2);
    private static final int REMEMBERED_LINKS = 500;
    private static final DateTimeFormatter FOOTER_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yyyy, HH:mm 'Uhr'", Locale.GERMAN);

    private static ScheduledExecutorService scheduler;
    // Links schon geposteter Artikel; beim Start aus den letzten Bot-Nachrichten im Kanal gefüllt
    private static final Set<String> postedLinks = new LinkedHashSet<>();
    private static boolean historyLoaded = false;
    private static int historyFailures = 0;
    // so oft wird bei Fehlern auf den Verlauf gewartet, danach wird ohne ihn gepostet
    private static final int MAX_HISTORY_FAILURES = 3;

    public static synchronized void start() {
        if (scheduler != null) return;
        scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "rss-thread");
            thread.setDaemon(true);
            return thread;
        });
        scheduler.scheduleWithFixedDelay(RssFeedTask::runSafely, 0, 15, TimeUnit.MINUTES);
        logger.log("rss feed task started (" + FEED_URL + ")");
    }

    private static void runSafely() {
        try {
            run();
        } catch (Exception e) {
            logger.error("Error during getting rss feed from " + FEED_URL, e);
        }
    }

    private static void run() throws Exception {
        Guild guild = KlotzscherPubGuild.getGuild();
        TextChannel channel = guild == null ? null : guild.getTextChannelById(NEWS_CHANNEL_ID);
        if (channel == null) {
            logger.warn("rss news channel " + NEWS_CHANNEL_ID + " not found");
            return;
        }
        if (!historyLoaded) {
            if (loadPostedLinks(channel)) {
                historyLoaded = true;
            } else if (++historyFailures < MAX_HISTORY_FAILURES) {
                return; // ohne Verlauf drohen Doppelposts: nächster Versuch in 15 Minuten
            } else {
                logger.warn("posting rss items without channel history, duplicates are possible");
                historyLoaded = true;
            }
        }

        ZonedDateTime oldest = ZonedDateTime.now().minus(MAX_AGE);
        List<FeedItem> items = RssReader.fetch(FEED_URL).stream()
                .filter(item -> item.published().isAfter(oldest))
                .filter(item -> !postedLinks.contains(item.link()))
                .sorted(Comparator.comparing(FeedItem::published))
                .toList();

        for (FeedItem item : items) {
            try {
                channel.sendMessageEmbeds(toEmbed(item)).complete();
                remember(item.link());
            } catch (Exception e) {
                logger.error("could not post rss item " + item.link(), e);
            }
        }
    }

    /**
     * Verhindert doppelte Posts nach einem Neustart: Die Embeds tragen den Artikel-Link als URL.
     * @return false, wenn der Verlauf nicht gelesen werden konnte
     */
    private static boolean loadPostedLinks(TextChannel channel) {
        try {
            long selfId = channel.getJDA().getSelfUser().getIdLong();
            List<Message> history = channel.getHistory().retrievePast(50).complete();
            for (Message message : history) {
                if (message.getAuthor().getIdLong() != selfId) continue;
                for (MessageEmbed embed : message.getEmbeds()) {
                    if (embed.getUrl() != null) remember(embed.getUrl());
                }
            }
            return true;
        } catch (Exception e) {
            logger.error("could not read history of rss news channel: " + e.getMessage(), null);
            return false;
        }
    }

    private static void remember(String link) {
        postedLinks.add(link);
        if (postedLinks.size() > REMEMBERED_LINKS) {
            postedLinks.remove(postedLinks.iterator().next());
        }
    }

    static MessageEmbed toEmbed(FeedItem item) {
        EmbedBuilder embedBuilder = new EmbedBuilder();
        embedBuilder.setColor(Color.YELLOW);
        embedBuilder.setTitle(shorten(item.title(), MessageEmbed.TITLE_MAX_LENGTH), item.link());
        embedBuilder.setDescription(shorten(item.description(), 1000) + "\n[Zum Artikel](" + item.link() + ")");
        embedBuilder.setAuthor("Sächsische Zeitung", "https://www.saechsische.de/");
        if (item.imageUrl() != null && item.imageUrl().length() <= MessageEmbed.URL_MAX_LENGTH) {
            embedBuilder.setThumbnail(item.imageUrl());
        }
        embedBuilder.setFooter(item.published().format(FOOTER_FORMAT));
        return embedBuilder.build();
    }
}
