package xyz.jupp.discord.survey;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import xyz.jupp.discord.survey.SurveyParser.FormatException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SurveyParserTest {

    private static SurveyQuestion text(String question, int max) {
        return new SurveyQuestion(question, max, List.of());
    }

    /** Genau so kam der Wunsch nach dem Fragebogen. */
    @Test
    void understandsTheOriginalRequest() throws FormatException {
        assertEquals(List.of(
                text("Positive Dinge", 5),
                text("Negative", 5),
                text("Mod Wünsche", 2),
                text("Genereller Wunsch (alles mögliche)", 1)
        ), SurveyParser.parse("""
                5 Positive Dinge/5 Negative Max.
                2 Mod Wünsche
                1 Genereller Wunsch (alles mögliche)
                """));
    }

    @Test
    void allTemplatesAreValid() throws FormatException {
        for (SurveyDraft.Template template : SurveyDraft.Template.values()) {
            if (template == SurveyDraft.Template.LEER) continue;
            assertFalse(SurveyParser.parse(SurveyDraft.fromTemplate("x", "1", template).questions()).isEmpty());
        }
    }

    @Test
    void readsCountsBulletsAndNumbering() throws FormatException {
        assertEquals(List.of(text("Lob", 3), text("5er-Runde ja oder nein", 1)), SurveyParser.parse("- 3x Lob\n\n* 5er-Runde ja oder nein"));
        assertEquals(List.of(text("Kritik", 1), text("Wünsche", 2)), SurveyParser.parse("1. Kritik\n2. 2 Wünsche"));
    }

    /** Zahlen, Schrägstriche und Doppelpunkte, die zur Frage gehören */
    @ParameterizedTest
    @ValueSource(strings = {"31. Dezember: wer feiert mit?", "2. Treffen", "1 Soll der Server 24/7 laufen?", "1 Passt 20 / 21 Uhr?",
            "Geschenkideen für Max", "Wie findest du Pepsi Max?"})
    void leavesQuestionsAlone(String input) throws FormatException {
        List<SurveyQuestion> questions = SurveyParser.parse(input);
        assertEquals(List.of(text(input.replaceFirst("^1 ", ""), 1)), questions);
        assertEquals(questions, SurveyParser.parse(questions.getFirst().toInput()), "Nochmal starten");
    }

    @Test
    void titlesWithColonsStayInOnePiece() throws FormatException {
        assertEquals(List.of("Call of Duty: Warzone", "CS2"), SurveyParser.parse("Welche Spiele? Call of Duty: Warzone | CS2").getFirst().options());
    }

    @Test
    void readsChoices() throws FormatException {
        assertEquals(List.of(
                new SurveyQuestion("Welche Tage?", 2, List.of("Fr", "Sa", "So")),
                new SurveyQuestion("Ab wann", 1, List.of("20:00", "21:00")),
                new SurveyQuestion("Passt 20/21 Uhr?", 1, List.of("Ja", "Nein"))
        ), SurveyParser.parse("2 Welche Tage? Fr | Sa | So\nAb wann: 20:00 | 21:00\nPasst 20/21 Uhr? Ja | Nein"));
    }

    @Test
    void moreAnswersThanOptionsMakeNoSense() throws FormatException {
        assertEquals(2, SurveyParser.parse("5 Dabei? Ja | Nein").getFirst().maxAnswers());
    }

    @Test
    void readsScales() throws FormatException {
        SurveyQuestion question = SurveyParser.parse("3 Wie war der Abend? 1-5").getFirst();
        assertEquals(new SurveyQuestion("Wie war der Abend?", 1, List.of("1", "2", "3", "4", "5")), question);
        assertTrue(question.isScale());
        assertFalse(SurveyParser.parse("Wann? 18 | 19 | 20").getFirst().isScale(), "Uhrzeiten haben keinen Durchschnitt");
        assertFalse(SurveyParser.parse("2 Welche Runden? 1 | 2 | 3").getFirst().isScale());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  \n ", "0 Dinge", "11 Dinge", "1\n2\n3\n4\n5\n6", "Fr | Sa", "Tag? Fr |", "Tag? Fr | fr", "Note? 5-1", "Note? 1-99"})
    void explainsWhatIsWrong(String input) {
        assertFalse(assertThrows(FormatException.class, () -> SurveyParser.parse(input)).getMessage().isBlank());
    }

    @Test
    void tooLongTextsAreRejected() {
        assertThrows(FormatException.class, () -> SurveyParser.parse("x".repeat(101)));
        assertThrows(FormatException.class, () -> SurveyParser.parse("Was? a | " + "x".repeat(101)));
    }

    /** "Nochmal starten" schreibt die Fragen zurück ins Formular. */
    @Test
    void questionsSurviveTheWayBackIntoTheForm() throws FormatException {
        List<SurveyQuestion> questions = SurveyParser.parse("""
                5 Positive Dinge
                2 Welche Tage? Fr | Sa | So
                Ab wann: 20:00 | 21:00
                3 Wann? 18 | 19 | 20 | 21
                Wie war es? 1-5""");
        String input = String.join("\n", questions.stream().map(SurveyQuestion::toInput).toList());
        assertEquals(questions, SurveyParser.parse(input));
    }

    @Test
    void splitsAnswersByLine() {
        assertEquals(List.of("Gute Leute", "Events", "Musik"), SurveyParser.parseEntries("- Gute Leute\n\n• Events\n  Musik  ", 5));
        assertEquals(List.of("Erstens", "Zweitens"), SurveyParser.parseEntries("1. Erstens\n2. Zweitens", 5));
        assertEquals(List.of("1. Mai Party"), SurveyParser.parseEntries("1. Mai Party", 5));
        assertEquals(List.of("30. Dezember", "2. Januar"), SurveyParser.parseEntries("30. Dezember\n2. Januar", 5));
        assertEquals(List.of("1. Mai", "2. Mai"), SurveyParser.parseEntries("1. Mai\n2. Mai", 5));
        assertEquals(List.of("- mehr Events\n- weniger Ping"), SurveyParser.parseEntries(" - mehr Events\n- weniger Ping\n", 1));
        assertEquals(List.of(), SurveyParser.parseEntries(" \n-\n", 5));
    }

    @Test
    void readsPollAnswers() throws FormatException {
        assertEquals(List.of("Freitag", "Samstag, spät"), SurveyParser.parsePollAnswers("Freitag | Samstag, spät"));
        assertEquals(List.of("Fr", "Sa"), SurveyParser.parsePollAnswers("Fr, Sa, Fr"));
        assertThrows(FormatException.class, () -> SurveyParser.parsePollAnswers("nur eine"));
        assertThrows(FormatException.class, () -> SurveyParser.parsePollAnswers("1|2|3|4|5|6|7|8|9|10|11"));
        assertThrows(FormatException.class, () -> SurveyParser.parsePollAnswers("a | " + "x".repeat(56)));
    }
}
