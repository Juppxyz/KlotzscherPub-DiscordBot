package xyz.jupp.discord.survey;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel;
import net.dv8tion.jda.api.interactions.Interaction;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import xyz.jupp.discord.core.KlotzscherPubGuild;
import xyz.jupp.discord.database.SurveyCollection;
import xyz.jupp.discord.log.LoggerUtil;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Abläufe der Fragebögen. Alles, was die Datenbank braucht, läuft nacheinander auf einem eigenen Thread: Das hält den
 * Discord-Thread frei, und Antworten, Beenden und Löschen kommen sich nicht in die Quere.
 */
public final class SurveyService {
    private SurveyService() {}

    private static final LoggerUtil logger = new LoggerUtil(SurveyService.class.getSimpleName());
    private static final long GUEST_ROLE_ID = 628504141030752256L;

    private static final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "survey-thread");
        thread.setDaemon(true);
        return thread;
    });
    private static boolean started = false;

    /** Startet das automatische Beenden abgelaufener Umfragen. */
    public static synchronized void start() {
        if (started) return;
        started = true;
        execute(SurveyCollection::createIndexes);
        executor.scheduleWithFixedDelay(() -> runLogged(SurveyService::closeDueSurveys), 1, 1, TimeUnit.MINUTES);
    }

    static void execute(@NotNull Runnable task) {
        executor.execute(() -> runLogged(task));
    }

    // eine Exception darf das regelmäßige Beenden nicht abbrechen
    private static void runLogged(Runnable task) {
        try {
            task.run();
        } catch (Exception e) {
            logger.error("survey task failed", e);
        }
    }


    // ---- Rechte ----

    /** Wer nur die Gast-Rolle hat, darf noch keine Umfragen starten. */
    public static boolean mayCreate(@NotNull Member member) {
        List<Role> roles = member.getRoles();
        return !(roles.size() == 1 && roles.getFirst().getIdLong() == GUEST_ROLE_ID);
    }

    /** @return warum hier kein Fragebogen gestartet werden kann, oder null, wenn alles passt */
    @Nullable
    static String channelProblem(@NotNull Interaction event) {
        if (!(event.getChannel() instanceof GuildMessageChannel channel)) return "Hier geht das leider nicht.";
        // Threads werden archiviert, danach ließe sich die Umfrage nicht mehr beenden
        if (channel.getType().isThread()) return "In Threads geht das leider nicht, nimm bitte einen normalen Kanal.";
        if (!channel.canTalk() || !channel.getGuild().getSelfMember().hasPermission(channel, Permission.MESSAGE_EMBED_LINKS)) {
            return "In diesem Kanal darf ich nicht schreiben oder keine Links einbetten. Gib mir die Rechte oder nimm einen anderen Kanal.";
        }
        return channel.canTalk(event.getMember()) ? null : "In diesem Kanal darfst du nichts schreiben. Nimm bitte einen anderen.";
    }

    /** Umfragen aus Kanälen, die ein Mitglied nicht sehen darf, tauchen auch in der Liste nicht auf. */
    static boolean maySee(@NotNull Member member, @NotNull Survey survey) {
        GuildMessageChannel channel = channelOf(survey);
        return channel != null && member.hasPermission(channel, Permission.VIEW_CHANNEL);
    }

    static boolean mayManage(@NotNull Member member, @NotNull Survey survey) {
        return survey.creatorId().equals(member.getId()) || member.hasPermission(Permission.MANAGE_SERVER);
    }


    // ---- Abläufe (nur auf dem Umfrage-Thread aufrufen) ----

    /**
     * Speichert den Fragebogen und stellt ihn in den Kanal.
     * @throws RuntimeException wenn die Nachricht nicht gesendet werden konnte; gespeichert ist dann nichts
     */
    @NotNull
    static Survey publish(@NotNull SurveyDraft draft, @NotNull List<SurveyQuestion> questions, @NotNull Member creator,
                          @NotNull GuildMessageChannel channel) {
        Survey survey = new Survey(SurveyCollection.newId(), channel.getId(), null, creator.getId(), creator.getEffectiveName(),
                draft.title(), draft.intro(), questions, draft.anonymous(), draft.anonymous() ? Survey.newSalt() : null,
                Instant.now().plusSeconds(TimeUnit.DAYS.toSeconds(draft.days())), null);
        SurveyCollection.insert(survey);
        try {
            Message message = channel.sendMessageEmbeds(SurveyMessages.surveyCard(survey, 0))
                    .setComponents(SurveyMessages.surveyButtons(survey)).complete();
            SurveyCollection.setMessageId(survey.id(), message.getId());
        } catch (RuntimeException e) {
            SurveyCollection.delete(survey.id());
            throw e;
        }
        logger.log("published survey " + survey.id(), creator.getId());
        return survey;
    }

    /** @return die beendete Umfrage; leer, wenn sie schon beendet war */
    static Optional<Survey> close(@NotNull Survey survey) {
        Optional<Survey> closed = SurveyCollection.close(survey.id());
        closed.ifPresent(SurveyService::refreshCard);
        return closed;
    }

    static void delete(@NotNull Survey survey) {
        SurveyCollection.delete(survey.id());
        GuildMessageChannel channel = channelOf(survey);
        if (channel != null && survey.messageId() != null) {
            channel.deleteMessageById(survey.messageId()).queue(null, error -> { /* schon weg */ });
        }
    }

    /** Aktualisiert Teilnehmerzahl und Status auf der Karte im Kanal. */
    static void refreshCard(@NotNull Survey survey) {
        GuildMessageChannel channel = channelOf(survey);
        if (channel == null || survey.messageId() == null) return;
        try {
            channel.editMessageEmbedsById(survey.messageId(), SurveyMessages.surveyCard(survey, SurveyCollection.countAnswers(survey.id())))
                    .setComponents(SurveyMessages.surveyButtons(survey))
                    .queue(null, error -> logger.warn("could not update card of survey " + survey.id() + ": " + error.getMessage()));
        } catch (RuntimeException e) {
            // z. B. Bot sieht den Kanal nicht mehr: Die Umfrage selbst ist davon nicht betroffen
            logger.warn("could not update card of survey " + survey.id() + ": " + e.getMessage());
        }
    }

    private static void closeDueSurveys() {
        // bei einer Discord-Störung warten, sonst bliebe die Karte im Kanal für immer offen
        if (KlotzscherPubGuild.getGuild() == null) return;
        for (Survey survey : SurveyCollection.findDue(Instant.now())) {
            close(survey).ifPresent(SurveyService::notifyCreator);
        }
    }

    private static void notifyCreator(Survey survey) {
        Guild guild = KlotzscherPubGuild.getGuild();
        if (guild == null || survey.messageId() == null) return;
        guild.getJDA().openPrivateChannelById(survey.creatorId())
                .flatMap(channel -> channel.sendMessage("🏁 Deine Umfrage **" + survey.title() + "** ist beendet. Das Ergebnis "
                        + "bekommst du über „Verwalten“: " + link(survey)))
                .queue(null, error -> { /* DMs geschlossen: egal */ });
    }

    @NotNull
    static String link(@NotNull Survey survey) {
        return Message.JUMP_URL.formatted(KlotzscherPubGuild.GUILD_ID, survey.channelId(), survey.messageId());
    }

    /** @return null, wenn es den Kanal nicht mehr gibt */
    @Nullable
    static GuildMessageChannel channelOf(Survey survey) {
        Guild guild = KlotzscherPubGuild.getGuild();
        return guild == null ? null : guild.getChannelById(GuildMessageChannel.class, survey.channelId());
    }
}
