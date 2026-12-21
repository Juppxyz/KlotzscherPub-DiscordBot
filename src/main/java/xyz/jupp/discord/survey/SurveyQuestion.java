package xyz.jupp.discord.survey;

import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.stream.IntStream;

/**
 * Eine Frage eines Fragebogens.
 *
 * @param text       die Frage
 * @param maxAnswers wie viele Antworten ein Mitglied höchstens geben darf
 * @param options    die Auswahlmöglichkeiten; leer = freie Texte
 */
public record SurveyQuestion(@NotNull String text, int maxAnswers, @NotNull List<String> options) {

    public SurveyQuestion {
        options = List.copyOf(options);
    }

    public boolean isChoice() {
        return !options.isEmpty();
    }

    /**
     * Fortlaufende Zahlen ab 0 oder 1, von denen man eine wählt ("1-5"): Dafür zeigt die Auswertung zusätzlich den
     * Durchschnitt. Uhrzeiten ("18 | 19 | 20") sind keine Skala.
     */
    public boolean isScale() {
        if (maxAnswers != 1 || options.size() < 2 || !options.stream().allMatch(option -> option.matches("\\d{1,2}"))) return false;
        int first = Integer.parseInt(options.getFirst());
        return first <= 1 && IntStream.range(0, options.size()).allMatch(i -> Integer.parseInt(options.get(i)) == first + i);
    }

    /** So, wie man die Frage im Formular eintippt (siehe {@link SurveyParser}). */
    public String toInput() {
        String line = maxAnswers + " " + text;
        if (!isChoice()) return line;
        return line + (text.endsWith("?") ? " " : ": ")
                + (isScale() ? options.getFirst() + "-" + options.getLast() : String.join(" | ", options));
    }
}
