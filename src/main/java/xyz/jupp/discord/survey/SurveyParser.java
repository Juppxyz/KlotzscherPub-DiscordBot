package xyz.jupp.discord.survey;

import net.dv8tion.jda.api.entities.messages.MessagePoll;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static xyz.jupp.discord.utils.TextUtil.shorten;

/**
 * Übersetzt die eingetippten Fragen in {@link SurveyQuestion}s. Eine Frage pro Zeile:
 * <pre>
 * 5 Positive Dinge                      bis zu 5 freie Antworten
 * 1 Genereller Wunsch                   eine freie Antwort (die 1 darf fehlen)
 * 2 Welche Tage passen? Fr | Sa | So    Auswahl, höchstens 2
 * Wie war der Abend? 1-5                Skala
 * 5 Positive Dinge/5 Negative Max.      zwei Fragen in einer Zeile
 * </pre>
 */
public final class SurveyParser {
    private SurveyParser() {}

    /** Ein Discord-Formular fasst höchstens fünf Felder. */
    public static final int MAX_QUESTIONS = 5;
    public static final int MAX_ANSWERS = 10;
    public static final int MAX_QUESTION_LENGTH = 100;
    public static final int MAX_OPTIONS = 25;
    public static final int MAX_OPTION_LENGTH = 100;

    private static final Pattern BULLET = Pattern.compile("^[-*•–]\\s+");
    /** "1. " am Zeilenanfang, aber nicht "1. Mai" */
    private static final Pattern NUMBERING = Pattern.compile(
            "^(\\d{1,2})[.)]\\s+(?!(?:Jan|Feb|Mär|Apr|Mai|Jun|Jul|Aug|Sep|Okt|Nov|Dez))", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern LEADING_COUNT = Pattern.compile("^(\\d{1,3})\\s*[x×]?\\s+(.+)$");
    /** "5 Negative Max." oder "(max)", aber nicht "Geschenkideen für Max" */
    private static final Pattern TRAILING_MAX = Pattern.compile("[\\s,(]+(?:max\\.?|Max\\.|MAX\\.?)\\)?$");
    private static final Pattern SCALE = Pattern.compile("^(.*[?:])\\s*(\\d{1,2})\\s*(?:-|–|bis)\\s*(\\d{1,2})$");
    /** "5 Positive Dinge/5 Negative": trennt nur, wenn beide Seiten mit einer Zahl anfangen, und nicht bei "24/7" */
    private static final Pattern TWO_IN_ONE = Pattern.compile(
            "^(\\d{1,3}\\s*[x×]?\\s+[^/]*[^/\\d\\s]\\s*)/\\s*(\\d{1,3}\\s*[x×]?\\s+.+)$");

    /** Die Eingabe passt nicht; die Meldung ist für den Ersteller gedacht. */
    public static final class FormatException extends Exception {
        public FormatException(String message) {
            super(message);
        }
    }

    /** Antworten einer Abstimmung, getrennt mit | oder ersatzweise mit ; oder Komma */
    @NotNull
    public static List<String> parsePollAnswers(@NotNull String input) throws FormatException {
        String separator = input.contains("|") ? "\\|" : input.contains(";") ? ";" : ",";
        List<String> answers = Arrays.stream(input.split(separator)).map(String::strip).filter(a -> !a.isEmpty()).distinct().toList();
        if (answers.size() < 2 || answers.size() > MessagePoll.MAX_ANSWERS) {
            throw new FormatException("Eine Abstimmung braucht 2 bis " + MessagePoll.MAX_ANSWERS
                    + " Antworten, getrennt mit |, zum Beispiel „Freitag | Samstag“.");
        }
        for (String answer : answers) {
            if (answer.length() > MessagePoll.MAX_ANSWER_TEXT_LENGTH) {
                throw new FormatException("„" + shorten(answer, 40) + "“ ist zu lang, höchstens "
                        + MessagePoll.MAX_ANSWER_TEXT_LENGTH + " Zeichen pro Antwort.");
            }
        }
        return answers;
    }

    @NotNull
    public static List<SurveyQuestion> parse(@NotNull String input) throws FormatException {
        List<SurveyQuestion> questions = new ArrayList<>();
        for (String line : splitLines(input)) {
            questions.add(parseQuestion(line));
        }
        if (questions.isEmpty()) {
            throw new FormatException("Es fehlt noch mindestens eine Frage.");
        }
        if (questions.size() > MAX_QUESTIONS) {
            throw new FormatException("Das sind " + questions.size() + " Fragen, in ein Discord-Formular passen höchstens "
                    + MAX_QUESTIONS + ".");
        }
        return questions;
    }

    private static List<String> splitLines(String input) {
        List<String> lines = new ArrayList<>();
        for (String line : withoutListMarks(input)) {
            while (true) {
                Matcher two = TWO_IN_ONE.matcher(line);
                if (line.contains("|") || !two.matches()) break;
                lines.add(two.group(1).strip());
                line = two.group(2).strip();
            }
            lines.add(line);
        }
        return lines;
    }

    /** Nicht leere Zeilen ohne Aufzählungszeichen. Nummern fallen nur weg, wenn alle Zeilen von 1 an durchnummeriert sind. */
    private static List<String> withoutListMarks(String input) {
        List<String> lines = input.lines().map(line -> BULLET.matcher(line.strip()).replaceFirst("").strip())
                .filter(line -> !line.isEmpty() && !line.equals("-")).toList();
        List<String> withoutNumbers = new ArrayList<>();
        for (String line : lines) {
            Matcher number = NUMBERING.matcher(line);
            if (lines.size() < 2 || !number.find() || Integer.parseInt(number.group(1)) != withoutNumbers.size() + 1) return lines;
            withoutNumbers.add(line.substring(number.end()));
        }
        return withoutNumbers;
    }

    private static SurveyQuestion parseQuestion(String line) throws FormatException {
        int maxAnswers = 1;
        String text = line;
        Matcher count = LEADING_COUNT.matcher(line);
        if (count.matches()) {
            maxAnswers = Integer.parseInt(count.group(1));
            text = count.group(2).strip();
            if (maxAnswers < 1 || maxAnswers > MAX_ANSWERS) {
                throw new FormatException("„" + line + "“: Die Zahl am Anfang sagt, wie viele Antworten erlaubt sind (1 bis "
                        + MAX_ANSWERS + ").");
            }
        }

        List<String> options = List.of();
        Matcher scale = SCALE.matcher(text);
        if (text.contains("|")) {
            int end = endOfQuestion(text);
            if (end < 0) {
                throw new FormatException("„" + line + "“: Schreib vor die Auswahl ein ? oder :, zum Beispiel "
                        + "„Welcher Tag? Fr | Sa | So“.");
            }
            options = parseOptions(line, text.substring(end + 1));
            text = text.substring(0, end + 1);
        } else if (scale.matches()) {
            options = parseScale(line, Integer.parseInt(scale.group(2)), Integer.parseInt(scale.group(3)));
            text = scale.group(1);
            maxAnswers = 1;
        }

        text = TRAILING_MAX.matcher(text.strip()).replaceFirst("");
        if (text.endsWith(":")) text = text.substring(0, text.length() - 1);
        text = text.strip();
        if (text.isEmpty()) {
            throw new FormatException("„" + line + "“: Hier fehlt die Frage.");
        }
        if (text.length() > MAX_QUESTION_LENGTH) {
            throw new FormatException("„" + shorten(text, 40) + "“ ist zu lang, höchstens " + MAX_QUESTION_LENGTH
                    + " Zeichen pro Frage.");
        }
        return new SurveyQuestion(text, options.isEmpty() ? maxAnswers : Math.min(maxAnswers, options.size()), options);
    }

    /** Das Fragezeichen vor der ersten Auswahlmöglichkeit, ohne Fragezeichen der letzte Doppelpunkt, sonst -1 */
    private static int endOfQuestion(String text) {
        String beforeOptions = text.substring(0, text.indexOf('|'));
        int question = beforeOptions.lastIndexOf('?');
        // Das ? hat Vorrang: "Welches Spiel? Call of Duty: Warzone | CS2". Und ": " statt ":" wegen "20:00 | 21:00"
        return question >= 0 ? question : beforeOptions.lastIndexOf(": ");
    }

    private static List<String> parseOptions(String line, String input) throws FormatException {
        List<String> options = Arrays.stream(input.split("\\|")).map(String::strip).filter(o -> !o.isEmpty()).toList();
        if (options.size() < 2 || options.size() > MAX_OPTIONS) {
            throw new FormatException("„" + line + "“: Eine Auswahl braucht 2 bis " + MAX_OPTIONS + " Möglichkeiten.");
        }
        for (String option : options) {
            if (option.length() > MAX_OPTION_LENGTH) {
                throw new FormatException("„" + shorten(option, 40) + "“ ist zu lang, höchstens " + MAX_OPTION_LENGTH
                        + " Zeichen pro Möglichkeit.");
            }
        }
        long distinct = options.stream().map(o -> o.toLowerCase(Locale.ROOT)).distinct().count();
        if (distinct != options.size()) {
            throw new FormatException("„" + line + "“: Eine Möglichkeit steht doppelt da.");
        }
        return options;
    }

    private static List<String> parseScale(String line, int from, int to) throws FormatException {
        if (to <= from || to - from >= MAX_OPTIONS) {
            throw new FormatException("„" + line + "“: Eine Skala geht von klein nach groß, zum Beispiel 1-5.");
        }
        LinkedHashSet<String> values = new LinkedHashSet<>();
        for (int value = from; value <= to; value++) values.add(String.valueOf(value));
        return List.copyOf(values);
    }

    /**
     * Zerlegt eine freie Antwort in einzelne Einträge: einer pro Zeile, Aufzählungszeichen fallen weg.
     * Bei nur einer erlaubten Antwort bleibt der Text, wie er ist.
     */
    @NotNull
    public static List<String> parseEntries(@NotNull String input, int maxAnswers) {
        if (maxAnswers > 1) return withoutListMarks(input);
        String text = input.strip();
        return text.isEmpty() || text.equals("-") ? List.of() : List.of(text);
    }
}
