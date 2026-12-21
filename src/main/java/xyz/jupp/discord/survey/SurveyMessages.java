package xyz.jupp.discord.survey;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.label.Label;
import net.dv8tion.jda.api.components.selections.SelectOption;
import net.dv8tion.jda.api.components.selections.StringSelectMenu;
import net.dv8tion.jda.api.components.textinput.TextInput;
import net.dv8tion.jda.api.components.textinput.TextInputStyle;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.modals.Modal;
import net.dv8tion.jda.api.utils.FileUpload;
import net.dv8tion.jda.api.utils.MarkdownSanitizer;
import net.dv8tion.jda.api.utils.TimeFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import xyz.jupp.discord.utils.TextUtil;

import java.awt.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

import static xyz.jupp.discord.survey.SurveyAction.*;
import static xyz.jupp.discord.utils.TextUtil.shorten;

/** Alles, was die Fragebögen in Discord anzeigen: Karten, Formulare und Knöpfe. Ohne Datenbank und ohne Logik. */
public final class SurveyMessages {
    private SurveyMessages() {}

    public static final int MAX_TITLE_LENGTH = Modal.MAX_TITLE_LENGTH;
    public static final int MAX_INTRO_LENGTH = 1000;
    private static final int MAX_QUESTIONS_INPUT = 2000;
    /** Zeichen pro erlaubter Antwort im Formular */
    private static final int LENGTH_PER_ANSWER = 300;

    // Felder der Formulare
    static final String FIELD_TITLE = "titel";
    static final String FIELD_INTRO = "einleitung";
    static final String FIELD_QUESTIONS = "fragen";
    static final String FIELD_ANONYMOUS = "namen";
    static final String FIELD_DAYS = "laufzeit";
    static final String FIELD_ANSWER = "frage-";

    private static final Pattern LINK = Pattern.compile("https?://\\S+");
    private static final Color OPEN_COLOR = new Color(0x57F287);
    private static final Color CLOSED_COLOR = new Color(0x99AAB5);


    // ---- die Karte im Kanal ----

    @NotNull
    public static MessageEmbed surveyCard(@NotNull Survey survey, long participants) {
        boolean closed = survey.closedAt() != null;
        StringBuilder description = new StringBuilder();
        if (!survey.intro().isEmpty()) description.append(survey.intro()).append("\n\n");
        for (int i = 0; i < survey.questions().size(); i++) {
            SurveyQuestion question = survey.questions().get(i);
            description.append("**").append(i + 1).append(".** ").append(escape(question.text()))
                    .append(" · *").append(answerHint(question)).append("*\n");
            if (question.isChoice() && !question.isScale()) {
                description.append("-# ").append(escape(shorten(String.join(" · ", question.options()), 300))).append('\n');
            }
        }
        description.append('\n').append(survey.anonymous()
                ? "🔒 **Anonym:** In der Auswertung steht nicht, wer was geschrieben hat."
                : "👤 **Mit Namen:** " + escape(survey.creatorName()) + " und das Team sehen, wer was geschrieben hat.");
        description.append('\n').append(closed
                ? "🏁 Beendet " + TimeFormat.RELATIVE.format(survey.closedAt())
                : "⏳ Endet " + TimeFormat.RELATIVE.format(survey.endsAt()) + " (" + TimeFormat.DATE_TIME_SHORT.format(survey.endsAt()) + ")");

        return new EmbedBuilder()
                .setTitle("📋 " + survey.title())
                .setDescription(description)
                .setColor(closed ? CLOSED_COLOR : OPEN_COLOR)
                .setFooter("Teilnahmen: " + participants + " · erstellt von " + survey.creatorName())
                .build();
    }

    @NotNull
    public static ActionRow surveyButtons(@NotNull Survey survey) {
        Button manage = Button.secondary(MANAGE.id(survey.id()), "Verwalten");
        if (survey.closedAt() != null) return ActionRow.of(manage);
        return ActionRow.of(Button.primary(PARTICIPATE.id(survey.id()), "Teilnehmen"), manage);
    }

    private static String answerHint(SurveyQuestion question) {
        if (question.isScale()) return question.options().getFirst() + " bis " + question.options().getLast();
        String unit = question.isChoice() ? "Auswahl" : "Antwort";
        return question.maxAnswers() == 1 ? "eine " + unit
                : "bis zu " + question.maxAnswers() + (question.isChoice() ? " auswählen" : " Antworten");
    }


    // ---- Formular zum Erstellen ----

    @NotNull
    public static Modal draftForm(@NotNull SurveyDraft draft) {
        TextInput.Builder title = TextInput.create(FIELD_TITLE, TextInputStyle.SHORT).setMaxLength(MAX_TITLE_LENGTH);
        if (!draft.title().isBlank()) title.setValue(draft.title());
        TextInput.Builder intro = TextInput.create(FIELD_INTRO, TextInputStyle.PARAGRAPH)
                .setMaxLength(MAX_INTRO_LENGTH).setRequired(false);
        if (!draft.intro().isBlank()) intro.setValue(draft.intro());
        TextInput.Builder questions = TextInput.create(FIELD_QUESTIONS, TextInputStyle.PARAGRAPH)
                .setMaxLength(Math.max(MAX_QUESTIONS_INPUT, draft.questions().length()))
                .setPlaceholder("5 Positive Dinge");
        if (!draft.questions().isBlank()) questions.setValue(draft.questions());

        return Modal.create(DRAFT_FORM.id(draft.id()), "Neuer Fragebogen")
                .addComponents(
                        Label.of("Titel", title.build()),
                        Label.of("Einleitung", "Worum geht es? Kann leer bleiben.", intro.build()),
                        Label.of("Fragen (höchstens " + SurveyParser.MAX_QUESTIONS + ")",
                                "Eine pro Zeile. Zahl davor = wie viele Antworten. Auswahl: 2 Welche Tage? Fr | Sa | So",
                                questions.build()),
                        Label.of("Wer hat was geschrieben?", StringSelectMenu.create(FIELD_ANONYMOUS)
                                .addOptions(
                                        SelectOption.of("Anonym", "ja").withDescription("Ergebnisse gibt es erst nach dem Ende"),
                                        SelectOption.of("Mit Namen", "nein").withDescription("Du und das Team sehen die Namen"))
                                .setDefaultValues(draft.anonymous() ? "ja" : "nein")
                                .build()),
                        Label.of("Laufzeit", StringSelectMenu.create(FIELD_DAYS)
                                .addOption("1 Tag", "1").addOption("3 Tage", "3").addOption("1 Woche", "7")
                                .addOption("2 Wochen", "14").addOption("4 Wochen", "28")
                                .setDefaultValues(String.valueOf(draft.days()))
                                .build()))
                .build();
    }

    @NotNull
    public static List<Button> draftButtons(@NotNull SurveyDraft draft) {
        return List.of(
                Button.success(DRAFT_PUBLISH.id(draft.id()), "Veröffentlichen"),
                Button.secondary(DRAFT_EDIT.id(draft.id()), "Bearbeiten"),
                Button.danger(DRAFT_DISCARD.id(draft.id()), "Verwerfen"));
    }


    // ---- Formular zum Teilnehmen ----

    /** @param previous die bisherige Antwort des Mitglieds, sie steht schon im Formular */
    @NotNull
    public static Modal answerForm(@NotNull Survey survey, @Nullable List<List<String>> previous) {
        List<Label> labels = new ArrayList<>();
        for (int i = 0; i < survey.questions().size(); i++) {
            List<String> values = previous != null && i < previous.size() ? previous.get(i) : List.of();
            labels.add(answerField(survey.questions().get(i), FIELD_ANSWER + i, values));
        }
        return Modal.create(ANSWER_FORM.id(survey.id()), survey.title()).addComponents(labels).build();
    }

    private static Label answerField(SurveyQuestion question, String fieldId, List<String> values) {
        boolean fits = question.text().length() <= Label.LABEL_MAX_LENGTH;
        String hint = fieldHint(question);
        String label = shorten(question.text(), Label.LABEL_MAX_LENGTH);
        String description = fits ? hint : question.text();

        if (question.isChoice()) {
            StringSelectMenu.Builder menu = StringSelectMenu.create(fieldId)
                    .setPlaceholder(hint)
                    .setRequiredRange(0, question.maxAnswers())
                    .setRequired(false);
            for (int i = 0; i < question.options().size(); i++) menu.addOption(question.options().get(i), String.valueOf(i));
            menu.setDefaultValues(IntStream.range(0, question.options().size())
                    .filter(i -> values.contains(question.options().get(i)))
                    .limit(question.maxAnswers())
                    .mapToObj(String::valueOf).toList());
            return Label.of(label, description, menu.build());
        }

        int maxLength = maxAnswerLength(question);
        TextInput.Builder input = TextInput.create(fieldId, TextInputStyle.PARAGRAPH)
                .setPlaceholder(hint)
                .setMaxLength(maxLength)
                .setRequired(false);
        String value = String.join("\n", values);
        if (!value.isBlank()) input.setValue(TextUtil.cut(value, maxLength));
        return Label.of(label, description, input.build());
    }

    private static String fieldHint(SurveyQuestion question) {
        if (question.isChoice()) {
            return question.maxAnswers() == 1 ? "Eine Auswahl, kann leer bleiben" : "Bis zu " + question.maxAnswers() + " auswählen, kann leer bleiben";
        }
        return question.maxAnswers() == 1 ? "Eine Antwort, kann leer bleiben"
                : "Bis zu " + question.maxAnswers() + " Antworten, jede in eine eigene Zeile";
    }

    static int maxAnswerLength(SurveyQuestion question) {
        // eine einzelne Antwort darf länger sein ("alles Mögliche")
        return question.maxAnswers() == 1 ? 1000 : Math.min(TextInput.MAX_VALUE_LENGTH, question.maxAnswers() * LENGTH_PER_ANSWER);
    }


    // ---- Verwalten ----

    @NotNull
    public static String managePanel(@NotNull Survey survey, long participants) {
        String text = "**" + escape(survey.title()) + "** · Teilnahmen: " + participants;
        if (!survey.isOpen()) return text + "\nDie Umfrage ist beendet.";
        return text + (survey.anonymous()
                ? "\nDie Umfrage ist anonym: Ergebnisse gibt es erst nach dem Ende, sonst ließe sich mitverfolgen, wer gerade was geschrieben hat."
                : "\nDie Umfrage läuft noch.");
    }

    @NotNull
    public static List<ActionRow> manageButtons(@NotNull Survey survey) {
        boolean open = survey.isOpen();
        List<Button> first = new ArrayList<>();
        if (!open || !survey.anonymous()) {
            first.add(Button.primary(RESULTS.id(survey.id()), open ? "Zwischenstand" : "Ergebnis ansehen"));
        }
        if (open) first.add(Button.danger(END.id(survey.id()), "Jetzt beenden"));
        else first.add(Button.success(SHARE.id(survey.id()), "Ergebnis im Kanal zeigen"));
        return List.of(ActionRow.of(first), ActionRow.of(
                Button.secondary(REUSE.id(survey.id()), "Nochmal starten"),
                Button.secondary(DELETE.id(survey.id()), "Löschen")));
    }


    // ---- Auswertung ----

    /** Namen stehen nie in der Karte, sondern bei Umfragen mit Namen nur in der Datei. */
    @NotNull
    public static MessageEmbed resultCard(@NotNull SurveyResults results) {
        EmbedBuilder embed = new EmbedBuilder()
                .setTitle("📊 " + results.survey().title())
                .setColor(results.survey().isOpen() ? OPEN_COLOR : CLOSED_COLOR)
                .setFooter((results.survey().isOpen() ? "Zwischenstand · " : "") + "Teilnahmen: " + results.participants());
        for (SurveyResults.QuestionResult result : results.questions()) {
            String name = result.question().text();
            if (result.question().isScale() && result.participants() > 0) {
                name += " · Ø " + SurveyResults.formatAverage(result.average());
            }
            embed.addField(name, resultLines(result), false);
        }
        return embed.build();
    }

    private static String resultLines(SurveyResults.QuestionResult result) {
        if (result.participants() == 0) return "*keine Antworten*";
        // 5 Felder zusammen müssen in die 6000 Zeichen einer Discord-Karte passen
        int limit = 950;
        StringBuilder lines = new StringBuilder();
        int shown = 0;
        for (SurveyResults.Entry entry : result.entries()) {
            String line = result.question().isChoice()
                    ? bar(entry.count(), result.participants()) + " " + escape(shorten(entry.text(), 60)) + " · **" + entry.count() + "**\n"
                    : "• " + escape(shorten(entry.text(), result.question().maxAnswers() == 1 ? 400 : 200)) + (entry.count() > 1 ? " **×" + entry.count() + "**" : "") + "\n";
            if (lines.length() + line.length() > limit) break;
            lines.append(line);
            shown++;
        }
        int hidden = result.entries().size() - shown;
        if (hidden > 0) lines.append("*… und ").append(hidden).append(" weitere in der Datei*");
        return lines.toString();
    }

    private static String bar(int count, int participants) {
        int filled = Math.round(10f * count / participants);
        return "▰".repeat(filled) + "▱".repeat(10 - filled);
    }

    /** Für Ersteller und Team, bei Umfragen mit Namen stehen sie darin */
    @NotNull
    public static List<FileUpload> resultFiles(@NotNull SurveyResults results) {
        return List.of(textFile(results, true),
                FileUpload.fromData(results.toCsv().getBytes(StandardCharsets.UTF_8), "auswertung.csv"));
    }

    /** Zum Zeigen im Kanal: alle Antworten, nie mit Namen */
    @NotNull
    public static FileUpload publicResultFile(@NotNull SurveyResults results) {
        return textFile(results, false);
    }

    private static FileUpload textFile(SurveyResults results, boolean withNames) {
        return FileUpload.fromData(results.toText(withNames).getBytes(StandardCharsets.UTF_8), "auswertung.txt");
    }


    /** Zeigt Sonderzeichen so, wie sie getippt wurden. Links bleiben unverändert, sonst gingen sie kaputt. */
    static String escape(String text) {
        String line = text.replaceAll("\\s+", " ");
        StringBuilder escaped = new StringBuilder();
        Matcher link = LINK.matcher(line);
        int end = 0;
        while (link.find()) {
            escaped.append(MarkdownSanitizer.escape(line.substring(end, link.start()))).append(link.group());
            end = link.end();
        }
        return escaped.append(MarkdownSanitizer.escape(line.substring(end))).toString();
    }
}
