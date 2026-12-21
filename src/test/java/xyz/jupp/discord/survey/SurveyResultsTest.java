package xyz.jupp.discord.survey;

import org.junit.jupiter.api.Test;
import xyz.jupp.discord.survey.Survey.Answer;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SurveyResultsTest {

    private static Survey survey(boolean anonymous) throws SurveyParser.FormatException {
        return new Survey("s1", "1", "2", "3", "Jupp", "Feedback", "", SurveyParser.parse("""
                5 Positive Dinge
                2 Welche Tage? Fr | Sa | So
                Wie war es? 1-5"""), anonymous, null, Instant.now(), Instant.now());
    }

    private static final List<Answer> ANSWERS = List.of(
            new Answer("a", "Anna", List.of(List.of("Mehr Events!", "Musik"), List.of("Sa", "So"), List.of("5"))),
            new Answer("b", "Ben", List.of(List.of("mehr  events", "mehr events"), List.of("Sa"), List.of("2"))),
            new Answer("c", "Cem", List.of(List.of("=1+1"), List.of(), List.of())));

    @Test
    void countsSameEntriesTogetherButOnlyOncePerMember() throws SurveyParser.FormatException {
        SurveyResults results = new SurveyResults(survey(false), ANSWERS);
        assertEquals(3, results.participants());
        var positive = results.questions().get(0);
        assertEquals("Mehr Events!", positive.entries().getFirst().text());
        assertEquals(2, positive.entries().getFirst().count());
        assertEquals(List.of("Anna", "Ben"), positive.entries().getFirst().names());
        assertEquals(3, positive.entries().size());
    }

    @Test
    void showsChoicesNobodyPickedAndAverages() throws SurveyParser.FormatException {
        SurveyResults results = new SurveyResults(survey(false), ANSWERS);
        var days = results.questions().get(1);
        assertEquals(2, days.participants());
        assertEquals(List.of("Sa", "So", "Fr"), days.entries().stream().map(SurveyResults.Entry::text).toList());
        assertEquals(0, days.entries().getLast().count());
        assertEquals(3.5, results.questions().get(2).average());
        assertEquals(List.of("1", "2", "3", "4", "5"), results.questions().get(2).entries().stream().map(SurveyResults.Entry::text).toList());
    }

    @Test
    void csvIsSafeForExcel() throws SurveyParser.FormatException {
        String csv = new SurveyResults(survey(false), ANSWERS).toCsv();
        assertTrue(csv.startsWith("\uFEFFFrage;Antwort;Anzahl;Von\r\n"));
        assertTrue(csv.contains("\"Positive Dinge\";\"Mehr Events!\";2;\"Anna, Ben\"\r\n"));
        assertTrue(csv.contains("\"'=1+1\""), "Formeln dürfen nicht laufen");
    }

    @Test
    void anonymousResultsContainNoNames() throws SurveyParser.FormatException {
        List<Answer> anonymous = ANSWERS.stream().map(a -> new Answer(a.participantKey(), null, a.values())).toList();
        SurveyResults results = new SurveyResults(survey(true), anonymous);
        String everything = results.toCsv() + results.toText(true) + SurveyMessages.resultCard(results).toData();
        for (String name : List.of("Anna", "Ben", "Cem")) assertFalse(everything.contains(name), name);
    }

    @Test
    void sharedTextContainsAnswersButNoNames() throws SurveyParser.FormatException {
        SurveyResults results = new SurveyResults(survey(false), ANSWERS);
        assertTrue(results.toText(true).contains("Anna"));
        assertFalse(results.toText(false).contains("Anna"));
        assertTrue(results.toText(false).contains("Mehr Events!"));
    }

    @Test
    void similarOptionsAreCountedSeparately() throws SurveyParser.FormatException {
        Survey survey = new Survey("s1", "1", "2", "3", "Jupp", "T", "", SurveyParser.parse("Kommst du? Ja | Ja!!! | Nein"), true, null,
                Instant.now(), Instant.now());
        SurveyResults results = new SurveyResults(survey, List.of(new Answer("a", null, List.of(List.of("Ja"))), new Answer("b", null, List.of(List.of("Ja!!!")))));
        assertEquals(List.of(1, 1, 0), results.questions().getFirst().entries().stream().map(SurveyResults.Entry::count).toList());
    }

    @Test
    void worksWithoutAnyAnswer() throws SurveyParser.FormatException {
        SurveyResults results = new SurveyResults(survey(true), List.of());
        assertTrue(Double.isNaN(results.questions().get(2).average()));
        assertTrue(results.toText(true).contains("(keine Antworten)"));
        assertNotNull(SurveyMessages.resultCard(results));
    }
}
