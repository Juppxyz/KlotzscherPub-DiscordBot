package xyz.jupp.discord.survey;

import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.Interaction;
import net.dv8tion.jda.api.interactions.callbacks.IReplyCallback;
import net.dv8tion.jda.api.interactions.modals.ModalMapping;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import xyz.jupp.discord.core.KlotzscherPubGuild;
import xyz.jupp.discord.database.SurveyCollection;
import xyz.jupp.discord.log.LoggerUtil;
import xyz.jupp.discord.utils.EmbedMessageUtil;

import java.awt.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import static xyz.jupp.discord.utils.TextUtil.shorten;

/** Knöpfe und Formulare der Fragebögen. Der Weg: Formular → Vorschau → Karte im Kanal → Teilnehmen → Auswertung. */
public class SurveyListener extends ListenerAdapter {

    private static final LoggerUtil logger = new LoggerUtil(SurveyListener.class.getSimpleName());

    // Unfertiges lebt nur im Speicher: Nach einem Neustart fängt man den Entwurf neu an
    private static final Map<String, SurveyDraft> drafts = lastEntries(200);
    // Antworten, die nicht gespeichert werden konnten (zu viele Einträge, Datenbank weg): stehen beim nächsten Versuch im Formular
    private static final Map<String, List<List<String>>> unsavedAnswers = lastEntries(200);
    // Umfragen, deren Formular gerade offen sein kann. Damit lassen sich Antworten auch ohne Datenbank lesen
    private static final Map<String, Survey> shownSurveys = lastEntries(50);


    /** /umfrage fragebogen: öffnet das Formular mit der gewählten Vorlage. */
    public static void startDraft(@NotNull SlashCommandInteractionEvent event, @NotNull SurveyDraft.Template template) {
        String problem = SurveyService.channelProblem(event);
        if (problem != null) {
            answer(event, problem, Color.ORANGE);
            return;
        }
        SurveyDraft draft = SurveyDraft.fromTemplate(newDraftId(), event.getUser().getId(), template);
        drafts.put(draft.id(), draft);
        event.replyModal(SurveyMessages.draftForm(draft)).queue();
    }

    /** /umfrage liste: laufende und zuletzt beendete Fragebögen, mit Knöpfen für die eigenen. */
    public static void showList(@NotNull SlashCommandInteractionEvent event) {
        event.deferReply(true).queue();
        run(event, () -> {
            List<Survey> surveys = new ArrayList<>(SurveyCollection.findOpen());
            surveys.addAll(SurveyCollection.findRecentlyClosed(5));
            surveys.removeIf(survey -> survey.messageId() == null // nie im Kanal angekommen
                    || !SurveyService.maySee(event.getMember(), survey) && !SurveyService.mayManage(event.getMember(), survey));
            if (surveys.isEmpty()) {
                answer(event, "Gerade gibt es keine Fragebögen. Starte einen mit `/umfrage fragebogen`.", Color.BLUE);
                return;
            }
            StringBuilder text = new StringBuilder();
            List<Button> buttons = new ArrayList<>();
            for (Survey survey : surveys.subList(0, Math.min(surveys.size(), 20))) {
                text.append(survey.isOpen() ? "🟢 " : "🏁 ")
                        .append('[').append(survey.title().replaceAll("[\\[\\]]", "")).append("](").append(SurveyService.link(survey)).append(')')
                        .append(" von ").append(survey.creatorName()).append('\n');
                if (SurveyService.mayManage(event.getMember(), survey)) {
                    buttons.add(Button.secondary(SurveyAction.MANAGE.id(survey.id()), shorten(survey.title(), 40)));
                }
            }
            if (!buttons.isEmpty()) text.append("\nVerwalten:");
            event.getHook().editOriginalEmbeds(EmbedMessageUtil.buildSlashCommand(text.toString(), Color.BLUE))
                    .setComponents(buttons.isEmpty() ? List.of() : ActionRow.partitionOf(buttons)).queue();
        });
    }


    @Override
    public void onButtonInteraction(@NotNull ButtonInteractionEvent event) {
        SurveyAction.parse(event.getComponentId()).filter(target -> isOnPub(event)).ifPresent(target -> run(event, () -> {
            switch (target.action()) {
                case PARTICIPATE, ANSWER_FIX -> openAnswerForm(event, target.id());
                case ANSWER_WITHDRAW -> withdrawAnswer(event, target.id());
                case DRAFT_EDIT -> withDraft(event, target.id(), draft -> event.replyModal(SurveyMessages.draftForm(draft)).queue());
                case DRAFT_PUBLISH -> withDraft(event, target.id(), draft -> publishDraft(event, draft));
                case DRAFT_DISCARD -> {
                    drafts.remove(target.id());
                    replaceMessage(event, "Entwurf verworfen.", Color.BLUE, List.of());
                }
                case MANAGE -> withManagedSurvey(event, target.id(), survey ->
                        event.reply(SurveyMessages.managePanel(survey, SurveyCollection.countAnswers(survey.id())))
                                .setComponents(SurveyMessages.manageButtons(survey)).setEphemeral(true).queue());
                case RESULTS -> withManagedSurvey(event, target.id(), survey -> showResults(event, survey));
                case SHARE -> withManagedSurvey(event, target.id(), survey -> shareResults(event, survey));
                case END -> withManagedSurvey(event, target.id(), survey ->
                        replaceMessage(event, "**" + survey.title() + "** jetzt beenden? Danach kann niemand mehr teilnehmen oder "
                                + "seine Antwort ändern.", Color.ORANGE,
                                List.of(Button.danger(SurveyAction.END_CONFIRM.id(survey.id()), "Ja, beenden"))));
                case END_CONFIRM -> withManagedSurvey(event, target.id(), survey -> endSurvey(event, survey));
                case DELETE -> withManagedSurvey(event, target.id(), survey ->
                        replaceMessage(event, "**" + survey.title() + "** mit allen Antworten löschen? Das lässt sich nicht "
                                + "rückgängig machen.", Color.RED,
                                List.of(Button.danger(SurveyAction.DELETE_CONFIRM.id(survey.id()), "Ja, endgültig löschen"))));
                case DELETE_CONFIRM -> withManagedSurvey(event, target.id(), survey -> {
                    SurveyService.delete(survey);
                    replaceMessage(event, "Umfrage und Antworten sind gelöscht.", Color.BLUE, List.of());
                });
                case REUSE -> withManagedSurvey(event, target.id(), survey -> {
                    SurveyDraft draft = SurveyDraft.fromSurvey(newDraftId(), event.getUser().getId(), survey);
                    drafts.put(draft.id(), draft);
                    event.replyModal(SurveyMessages.draftForm(draft)).queue();
                });
                case DRAFT_FORM, ANSWER_FORM -> { /* das sind Formulare, keine Knöpfe */ }
            }
        }));
    }

    @Override
    public void onModalInteraction(@NotNull ModalInteractionEvent event) {
        SurveyAction.parse(event.getModalId()).filter(target -> isOnPub(event)).ifPresent(target -> {
            if (target.action() == SurveyAction.DRAFT_FORM) run(event, () -> previewDraft(event, target.id()));
            if (target.action() == SurveyAction.ANSWER_FORM) run(event, () -> submitAnswer(event, target.id()));
        });
    }


    // ---- Erstellen ----

    private static void previewDraft(ModalInteractionEvent event, String draftId) {
        SurveyDraft draft = new SurveyDraft(draftId, event.getUser().getId(),
                textOf(event, SurveyMessages.FIELD_TITLE), textOf(event, SurveyMessages.FIELD_INTRO),
                textOf(event, SurveyMessages.FIELD_QUESTIONS),
                !choicesOf(event, SurveyMessages.FIELD_ANONYMOUS).contains("nein"),
                choicesOf(event, SurveyMessages.FIELD_DAYS).stream().findFirst().map(Integer::parseInt).orElse(SurveyDraft.DEFAULT_DAYS));
        drafts.put(draftId, draft);

        List<MessageEmbed> embeds;
        List<Button> buttons = SurveyMessages.draftButtons(draft);
        try {
            if (draft.title().isBlank()) throw new IllegalArgumentException("Es fehlt noch ein Titel.");
            Survey preview = new Survey(draftId, event.getChannelId(), null, draft.creatorId(), event.getMember().getEffectiveName(),
                    draft.title(), draft.intro(), SurveyParser.parse(draft.questions()), draft.anonymous(), null,
                    Instant.now().plus(draft.days(), ChronoUnit.DAYS), null);
            embeds = List.of(
                    EmbedMessageUtil.buildSlashCommand("So sieht die Umfrage aus. Noch sieht sie niemand außer dir.", Color.BLUE),
                    SurveyMessages.surveyCard(preview, 0));
        } catch (SurveyParser.FormatException | IllegalArgumentException e) {
            embeds = List.of(EmbedMessageUtil.buildSlashCommand("Das passt noch nicht: " + e.getMessage()
                    + "\n\nDeine Eingaben sind noch da, klick auf „Bearbeiten“.", Color.ORANGE));
            buttons = buttons.subList(1, buttons.size()); // ohne "Veröffentlichen"
        }

        if (isFromOwnMessage(event)) event.editMessageEmbeds(embeds).setContent("").setComponents(ActionRow.of(buttons)).queue();
        else event.replyEmbeds(embeds).setComponents(ActionRow.of(buttons)).setEphemeral(true).queue();
    }

    private static void publishDraft(ButtonInteractionEvent event, SurveyDraft draft) {
        String problem = SurveyService.channelProblem(event);
        if (problem != null) {
            answer(event, problem, Color.ORANGE);
            return;
        }
        List<SurveyQuestion> questions;
        try {
            questions = SurveyParser.parse(draft.questions());
        } catch (SurveyParser.FormatException e) {
            answer(event, e.getMessage(), Color.ORANGE);
            return;
        }
        event.deferEdit().queue();
        drafts.remove(draft.id()); // ein zweiter Klick veröffentlicht nicht noch einmal
        try {
            Survey survey = SurveyService.publish(draft, questions, event.getMember(), (GuildMessageChannel) event.getChannel());
            replaceMessage(event, "Die Umfrage **" + survey.title() + "** ist online.", Color.GREEN, List.of());
        } catch (RuntimeException e) {
            drafts.put(draft.id(), draft);
            throw e;
        }
    }


    // ---- Teilnehmen ----

    private static void openAnswerForm(ButtonInteractionEvent event, String surveyId) {
        Survey survey = SurveyCollection.find(surveyId).orElse(null);
        if (!checkOpen(event, survey)) return;
        shownSurveys.put(survey.id(), survey);
        List<List<String>> previous = unsavedAnswers.get(unsavedKey(event, survey.id()));
        if (previous == null) {
            previous = SurveyCollection.findAnswer(survey.id(), survey.participantKey(event.getUser().getId()))
                    .map(Survey.Answer::values).orElse(null);
        }
        event.replyModal(SurveyMessages.answerForm(survey, previous)).queue();
    }

    private static void submitAnswer(ModalInteractionEvent event, String surveyId) {
        if (isFromOwnMessage(event)) event.deferEdit().queue();
        else event.deferReply(true).queue();
        try {
            Survey survey = SurveyCollection.find(surveyId).orElse(null);
            if (checkOpen(event, survey)) saveAnswer(event, survey, readAnswer(event, survey));
        } catch (RuntimeException e) {
            // Datenbank weg: Das Formular ist schon zu, also das Getippte aufheben
            logger.error("could not save survey answer", e);
            Survey shown = shownSurveys.get(surveyId);
            if (shown != null) unsavedAnswers.put(unsavedKey(event, surveyId), readAnswer(event, shown));
            replaceMessage(event, "Speichern hat gerade nicht geklappt. " + (shown == null ? "Versuch es bitte später nochmal."
                    : "Deine Eingaben sind noch da, versuch es bitte gleich nochmal."), Color.RED,
                    List.of(Button.primary(SurveyAction.ANSWER_FIX.id(surveyId), "Nochmal versuchen")));
        }
    }

    private static List<List<String>> readAnswer(ModalInteractionEvent event, Survey survey) {
        List<List<String>> values = new ArrayList<>();
        for (int i = 0; i < survey.questions().size(); i++) {
            SurveyQuestion question = survey.questions().get(i);
            String field = SurveyMessages.FIELD_ANSWER + i;
            values.add(question.isChoice()
                    ? choicesOf(event, field).stream().map(option -> question.options().get(Integer.parseInt(option))).toList()
                    : SurveyParser.parseEntries(textOf(event, field), question.maxAnswers()));
        }
        return values;
    }

    private static void saveAnswer(ModalInteractionEvent event, Survey survey, List<List<String>> values) {
        String memberId = event.getUser().getId();
        Survey.Answer answer = new Survey.Answer(survey.participantKey(memberId),
                survey.anonymous() ? null : event.getMember().getEffectiveName(), values);
        Button withdraw = Button.secondary(SurveyAction.ANSWER_WITHDRAW.id(survey.id()), "Antwort zurückziehen");

        if (answer.isEmpty()) {
            boolean answeredBefore = SurveyCollection.findAnswer(survey.id(), answer.participantKey()).isPresent();
            replaceMessage(event, answeredBefore ? "Du hast alles geleert. Deine bisherige Antwort zählt aber noch, bis du sie zurückziehst."
                    : "Du hast noch nichts eingetragen.", Color.ORANGE, answeredBefore ? List.of(withdraw) : List.of());
            return;
        }
        for (int i = 0; i < values.size(); i++) {
            SurveyQuestion question = survey.questions().get(i);
            if (values.get(i).size() <= question.maxAnswers()) continue;
            unsavedAnswers.put(unsavedKey(event, survey.id()), values);
            replaceMessage(event, "Bei „" + question.text() + "“ sind höchstens " + question.maxAnswers() + " Antworten erlaubt, das sind "
                            + values.get(i).size() + ".\nDeine Eingaben sind noch da.", Color.ORANGE,
                    List.of(Button.primary(SurveyAction.ANSWER_FIX.id(survey.id()), "Korrigieren")));
            return;
        }

        SurveyCollection.saveAnswer(survey.id(), answer);
        unsavedAnswers.remove(unsavedKey(event, survey.id()));
        SurveyService.refreshCard(survey);
        replaceMessage(event, "Danke, deine Antwort ist gespeichert! Bis zum Ende der Umfrage kannst du sie über „Teilnehmen“ ändern.",
                Color.GREEN, List.of(withdraw));
    }

    private static void withdrawAnswer(ButtonInteractionEvent event, String surveyId) {
        Survey survey = SurveyCollection.find(surveyId).orElse(null);
        if (!checkOpen(event, survey)) return;
        boolean deleted = SurveyCollection.deleteAnswer(survey.id(), survey.participantKey(event.getUser().getId()));
        unsavedAnswers.remove(unsavedKey(event, survey.id()));
        if (deleted) SurveyService.refreshCard(survey);
        replaceMessage(event, deleted ? "Deine Antwort ist gelöscht." : "Von dir gibt es hier keine Antwort.", Color.BLUE, List.of());
    }

    private static boolean checkOpen(IReplyCallback event, @Nullable Survey survey) {
        if (survey != null && survey.isOpen()) return true;
        answer(event, survey == null ? "Diese Umfrage gibt es nicht mehr." : "Diese Umfrage ist schon beendet.", Color.ORANGE);
        return false;
    }


    // ---- Verwalten ----

    private static void showResults(ButtonInteractionEvent event, Survey survey) {
        if (!checkResultsVisible(event, survey)) return;
        event.deferReply(true).queue();
        SurveyResults results = new SurveyResults(survey, SurveyCollection.findAnswers(survey.id()));
        event.getHook().editOriginalEmbeds(SurveyMessages.resultCard(results))
                .setFiles(SurveyMessages.resultFiles(results))
                .queue(null, error -> {
                    logger.error("could not show survey results: " + error.getMessage(), null);
                    answer(event, "Das Ergebnis lässt sich gerade nicht anzeigen.", Color.RED);
                });
    }

    private static void shareResults(ButtonInteractionEvent event, Survey survey) {
        if (!checkResultsVisible(event, survey)) return;
        // immer in den Kanal der Umfrage, auch wenn man sie über die Liste woanders verwaltet
        GuildMessageChannel channel = SurveyService.channelOf(survey);
        if (channel == null) {
            answer(event, "Den Kanal der Umfrage gibt es nicht mehr.", Color.ORANGE);
            return;
        }
        event.deferEdit().queue();
        SurveyResults results = new SurveyResults(survey, SurveyCollection.findAnswers(survey.id()));
        channel.sendMessageEmbeds(SurveyMessages.resultCard(results)).addFiles(SurveyMessages.publicResultFile(results)).complete();
        replaceMessage(event, "Das Ergebnis steht jetzt in " + channel.getAsMention() + ", ohne Namen.", Color.GREEN, List.of());
    }

    private static void endSurvey(ButtonInteractionEvent event, Survey survey) {
        Survey closed = SurveyService.close(survey).or(() -> SurveyCollection.find(survey.id())).orElse(survey);
        event.editMessageEmbeds(EmbedMessageUtil.buildSlashCommand(
                        SurveyMessages.managePanel(closed, SurveyCollection.countAnswers(closed.id())), Color.BLUE))
                .setComponents(SurveyMessages.manageButtons(closed)).queue();
    }

    private static boolean checkResultsVisible(IReplyCallback event, Survey survey) {
        if (!survey.anonymous() || !survey.isOpen()) return true;
        answer(event, "Die Umfrage ist anonym, Ergebnisse gibt es erst nach dem Ende.", Color.ORANGE);
        return false;
    }


    // ---- Hilfen ----

    private static void withDraft(ButtonInteractionEvent event, String draftId, Consumer<SurveyDraft> action) {
        SurveyDraft draft = drafts.get(draftId);
        if (draft != null && draft.creatorId().equals(event.getUser().getId())) action.accept(draft);
        else replaceMessage(event, "Den Entwurf gibt es nicht mehr. Starte bitte neu mit `/umfrage fragebogen`.", Color.ORANGE, List.of());
    }

    private static void withManagedSurvey(ButtonInteractionEvent event, String surveyId, Consumer<Survey> action) {
        Survey survey = SurveyCollection.find(surveyId).orElse(null);
        if (survey == null) answer(event, "Diese Umfrage gibt es nicht mehr.", Color.ORANGE);
        else if (!SurveyService.mayManage(event.getMember(), survey)) {
            answer(event, "Verwalten können die Umfrage nur " + survey.creatorName() + " und das Team.", Color.ORANGE);
        } else action.accept(survey);
    }

    private static boolean isOnPub(Interaction event) {
        return event.getGuild() != null && event.getGuild().getIdLong() == KlotzscherPubGuild.GUILD_ID && event.getMember() != null;
    }

    /** Kommt das Formular aus einer Nachricht, die nur dieses Mitglied sieht, wird sie ersetzt statt eine neue zu schicken. */
    private static boolean isFromOwnMessage(ModalInteractionEvent event) {
        return event.getMessage() != null && event.getMessage().isEphemeral();
    }

    /** Führt eine Aktion auf dem Umfrage-Thread aus und sagt Bescheid, wenn sie scheitert. */
    private static void run(IReplyCallback event, Runnable action) {
        SurveyService.execute(() -> {
            try {
                action.run();
            } catch (Exception | LinkageError e) {
                logger.error("survey interaction failed: " + e, e instanceof Exception exception ? exception : null);
                answer(event, "Huch, das hat leider nicht geklappt. Versuch es bitte später nochmal.", Color.RED);
            }
        });
    }

    /** Antwortet nur für dieses Mitglied sichtbar, egal ob die Interaction schon bestätigt ist. */
    private static void answer(IReplyCallback event, String text, Color color) {
        MessageEmbed embed = EmbedMessageUtil.buildSlashCommand(text, color);
        if (event.isAcknowledged()) event.getHook().sendMessageEmbeds(embed).setEphemeral(true).queue();
        else event.replyEmbeds(embed).setEphemeral(true).queue();
    }

    /** Ersetzt die Nachricht mit dem Knopf bzw. die angekündigte Antwort. */
    private static void replaceMessage(IReplyCallback event, String text, Color color, List<Button> buttons) {
        MessageEmbed embed = EmbedMessageUtil.buildSlashCommand(text, color);
        List<ActionRow> rows = buttons.isEmpty() ? List.of() : List.of(ActionRow.of(buttons));
        if (!event.isAcknowledged() && event instanceof ButtonInteractionEvent button) button.deferEdit().queue();
        event.getHook().editOriginalEmbeds(embed).setContent("").setComponents(rows).queue();
    }

    private static String textOf(ModalInteractionEvent event, String field) {
        ModalMapping value = event.getValue(field);
        return value == null ? "" : value.getAsString().strip();
    }

    private static List<String> choicesOf(ModalInteractionEvent event, String field) {
        ModalMapping value = event.getValue(field);
        return value == null ? List.of() : value.getAsStringList();
    }

    private static String unsavedKey(Interaction event, String surveyId) {
        return surveyId + ":" + event.getUser().getId();
    }

    private static String newDraftId() {
        return UUID.randomUUID().toString();
    }

    private static <V> Map<String, V> lastEntries(int maxSize) {
        return Collections.synchronizedMap(new LinkedHashMap<>() {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, V> eldest) {
                return size() > maxSize;
            }
        });
    }
}
