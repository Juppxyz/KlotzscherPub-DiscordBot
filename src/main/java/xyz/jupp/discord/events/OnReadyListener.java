package xyz.jupp.discord.events;

import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.events.guild.GuildAvailableEvent;
import net.dv8tion.jda.api.events.guild.GuildJoinEvent;
import net.dv8tion.jda.api.events.guild.GuildReadyEvent;
import net.dv8tion.jda.api.events.session.ReadyEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import org.jetbrains.annotations.NotNull;
import xyz.jupp.discord.core.KlotzscherPubGuild;
import xyz.jupp.discord.log.LoggerUtil;
import xyz.jupp.discord.survey.SurveyService;
import xyz.jupp.discord.tasks.RssFeedTask;

/**
 * Startet die Funktionen des Bots. Der Bot gehört nur auf den KlotzscherPub: fremde Server verlässt er,
 * statt herunterzufahren (Herunterfahren hieße bei 'restart: unless-stopped' eine Neustart-Schleife).
 */
public class OnReadyListener extends ListenerAdapter {

    private final static LoggerUtil logger = new LoggerUtil(OnReadyListener.class.getSimpleName());


    /**
     * Einmal pro Prozess, nach den GuildReadyEvents aller Server. Die Hintergrundaufgaben holen sich den Server
     * bei jedem Lauf selbst und warten, bis er da ist.
     */
    @Override
    public void onReady(@NotNull ReadyEvent event) {
        if (KlotzscherPubGuild.getGuild() == null) {
            logger.warn("the KlotzscherPub guild (" + KlotzscherPubGuild.GUILD_ID + ") is not available yet");
        }
        runStep("rss feed", RssFeedTask::start);
        runStep("surveys", SurveyService::start);
    }

    /** Server fertig geladen: beim Start und nach einem Neuaufbau der Session. */
    @Override
    public void onGuildReady(@NotNull GuildReadyEvent event) {
        setUpGuild(event.getGuild());
    }

    /** Server nach einer Discord-Störung wieder verfügbar. */
    @Override
    public void onGuildAvailable(@NotNull GuildAvailableEvent event) {
        setUpGuild(event.getGuild());
    }

    @Override
    public void onGuildJoin(@NotNull GuildJoinEvent event) {
        setUpGuild(event.getGuild());
    }

    private static void setUpGuild(@NotNull Guild guild) {
        if (leaveIfForeign(guild)) return;
        logger.log("the KlotzscherPub guild is ready.");
        // jeder Schritt einzeln: ein Fehler im Mitgliederzähler darf die Zeiterfassung nicht verhindern
        runStep("voice sessions", () -> RegularRoleListener.reconcile(guild));
        runStep("member count", MembersCountChannelListener::updateMemberCountChannel);
    }

    /** @return true, wenn es ein fremder Server war */
    private static boolean leaveIfForeign(@NotNull Guild guild) {
        if (guild.getIdLong() == KlotzscherPubGuild.GUILD_ID) return false;
        logger.warn("leaving foreign guild " + guild.getName() + " (" + guild.getId() + "), the bot can only be used on the KlotzscherPub");
        guild.leave().queue(null, error -> logger.error("could not leave guild " + guild.getId() + ": " + error.getMessage(), null));
        return true;
    }

    private static void runStep(@NotNull String name, @NotNull Runnable step) {
        try {
            step.run();
        } catch (Exception e) {
            logger.error("startup step '" + name + "' failed", e);
        } catch (LinkageError e) {
            // z. B. NoClassDefFoundError, wenn die MongoDB-Verbindung beim Start gescheitert ist
            logger.error("startup step '" + name + "' failed: " + e, null);
        }
    }

}
