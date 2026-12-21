package xyz.jupp.discord.survey;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Wertet die Antworten eines Fragebogens aus. Gleiche Einträge werden zusammengezählt. Die Reihenfolge ist überall
 * "häufigste zuerst, dann alphabetisch", damit sie bei anonymen Umfragen nicht verrät, wer wann geantwortet hat.
 */
public final class SurveyResults {

    /** Ein Eintrag mit der Zahl der Mitglieder, die ihn genannt haben, und (nur bei Umfragen mit Namen) den Namen */
    public record Entry(@NotNull String text, int count, @NotNull List<String> names) {}

    /** @param participants wie viele Mitglieder diese Frage beantwortet haben */
    public record QuestionResult(@NotNull SurveyQuestion question, int participants, @NotNull List<Entry> entries) {

        /** Durchschnitt einer Skala, NaN ohne Antworten */
        public double average() {
            int sum = 0;
            int count = 0;
            for (Entry entry : entries) {
                sum += Integer.parseInt(entry.text()) * entry.count();
                count += entry.count();
            }
            return count == 0 ? Double.NaN : (double) sum / count;
        }
    }

    private final Survey survey;
    private final int participants;
    private final List<QuestionResult> questions = new ArrayList<>();

    public SurveyResults(@NotNull Survey survey, @NotNull List<Survey.Answer> answers) {
        this.survey = survey;
        this.participants = answers.size();
        for (int i = 0; i < survey.questions().size(); i++) {
            questions.add(evaluate(survey.questions().get(i), i, answers));
        }
    }

    public Survey survey() {
        return survey;
    }

    public int participants() {
        return participants;
    }

    public List<QuestionResult> questions() {
        return questions;
    }

    private static QuestionResult evaluate(SurveyQuestion question, int index, List<Survey.Answer> answers) {
        Map<String, Entry> entries = new LinkedHashMap<>();
        // bei einer Auswahl auch zeigen, was niemand gewählt hat
        for (String option : question.options()) entries.put(option, new Entry(option, 0, List.of()));

        int participants = 0;
        for (Survey.Answer answer : answers) {
            List<String> values = index < answer.values().size() ? answer.values().get(index) : List.of();
            if (values.isEmpty()) continue;
            participants++;
            // wer dasselbe zweimal schreibt, zählt einmal
            Map<String, String> distinct = new LinkedHashMap<>();
            for (String value : values) distinct.putIfAbsent(question.isChoice() ? value : normalize(value), value);
            distinct.forEach((key, value) -> entries.merge(key, new Entry(value, 1, names(answer)), SurveyResults::add));
        }

        List<Entry> sorted = new ArrayList<>(entries.values());
        if (!question.isScale()) {
            sorted.sort(Comparator.comparingInt(Entry::count).reversed()
                    .thenComparing(Entry::text, String.CASE_INSENSITIVE_ORDER));
        }
        return new QuestionResult(question, participants, sorted);
    }

    private static List<String> names(Survey.Answer answer) {
        return answer.name() == null ? List.of() : List.of(answer.name());
    }

    private static Entry add(Entry old, Entry added) {
        List<String> names = new ArrayList<>(old.names());
        names.addAll(added.names());
        return new Entry(old.text(), old.count() + added.count(), names);
    }

    /** "Mehr Events!" und "mehr  events" sind derselbe Eintrag. */
    static String normalize(String entry) {
        String normalized = entry.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").replaceAll("[\\s.!,;]+$", "").strip();
        return normalized.isEmpty() ? entry : normalized;
    }


    /** Die ganze Auswertung zum Lesen. Namen gibt es nur auf Wunsch und nur, wenn die Umfrage nicht anonym ist. */
    @NotNull
    public String toText(boolean withNames) {
        StringBuilder text = new StringBuilder();
        text.append(survey.title()).append('\n').append("=".repeat(survey.title().length())).append("\n\n");
        if (!survey.intro().isEmpty()) text.append(survey.intro()).append("\n\n");
        text.append("Teilnahmen: ").append(participants).append('\n');
        for (QuestionResult result : questions) {
            text.append('\n').append(result.question().text()).append('\n')
                    .append("-".repeat(result.question().text().length())).append('\n');
            if (result.participants() == 0) text.append("(keine Antworten)\n");
            else if (result.question().isScale()) {
                text.append("Durchschnitt: ").append(formatAverage(result.average())).append('\n');
            }
            for (Entry entry : result.entries()) {
                if (entry.count() == 0 && result.participants() == 0) continue;
                text.append("- ").append(entry.text().replaceAll("\\R", "\n  "));
                if (entry.count() != 1 || result.question().isChoice()) text.append(" (").append(entry.count()).append("x)");
                if (withNames && !entry.names().isEmpty()) text.append("  [").append(String.join(", ", entry.names())).append(']');
                text.append('\n');
            }
        }
        return text.toString();
    }

    /** Eine Zeile pro Eintrag, für Excel und Co. (Semikolon und BOM, sonst zeigt ein deutsches Excel Zeichensalat) */
    @NotNull
    public String toCsv() {
        StringBuilder csv = new StringBuilder("\uFEFF");
        csv.append(survey.anonymous() ? "Frage;Antwort;Anzahl\r\n" : "Frage;Antwort;Anzahl;Von\r\n");
        for (QuestionResult result : questions) {
            for (Entry entry : result.entries()) {
                csv.append(csvCell(result.question().text())).append(';')
                        .append(csvCell(entry.text())).append(';')
                        .append(entry.count());
                if (!survey.anonymous()) csv.append(';').append(csvCell(String.join(", ", entry.names())));
                csv.append("\r\n");
            }
        }
        return csv.toString();
    }

    static String formatAverage(double average) {
        return String.format(Locale.GERMAN, "%.1f", average);
    }

    private static String csvCell(String value) {
        // Texte von Mitgliedern dürfen in Excel nicht als Formel laufen
        String safe = value.matches("(?s)^[=+\\-@\\t\\r].*") ? "'" + value : value;
        return '"' + safe.replace("\"", "\"\"") + '"';
    }
}
