package xyz.jupp.discord.database;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import xyz.jupp.discord.survey.Survey;
import xyz.jupp.discord.survey.SurveyParser;
import xyz.jupp.discord.survey.SurveyQuestion;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Prüft das SQL gegen ein echtes PostgreSQL. Läuft nur, wenn TEST_DATABASE_URL gesetzt ist, und LEERT die Tabellen dort:
 * <pre>
 * docker run --rm -d --name pub-test -e POSTGRES_PASSWORD=test -p 127.0.0.1:55432:5432 postgres:18-alpine
 * TEST_DATABASE_URL=jdbc:postgresql://127.0.0.1:55432/postgres mvn test
 * </pre>
 */
@EnabledIfEnvironmentVariable(named = "TEST_DATABASE_URL", matches = ".+")
class DatabaseTest {

    @BeforeAll
    static void connect() {
        Database.connect(System.getenv("TEST_DATABASE_URL"), "postgres", "test");
    }

    @BeforeEach
    void clear() {
        Database.update("TRUNCATE stammkunden, mitgliederzahl, logs, umfragen, umfrage_antworten");
    }

    private static Survey survey(boolean anonymous, Instant endsAt) throws SurveyParser.FormatException {
        List<SurveyQuestion> questions = SurveyParser.parse("5 Positive Dinge\n2 Tage? Fr | Sa | So\nWie war es? 1-5");
        return new Survey(SurveyStore.newId(), "10", null, "100", "Jupp 😀", "Feedback", "Hallo\n\"Pub\"", questions, anonymous,
                anonymous ? Survey.newSalt() : null, endsAt.truncatedTo(ChronoUnit.MILLIS), null);
    }

    @Test
    void schemaCanBeAppliedRepeatedly() {
        RegularStore.addActiveTime("1", "Anna", 1000);
        Database.createTables(Database.dataSource());
        assertEquals(1000, RegularStore.getActiveTime("1"), "vorhandene Daten bleiben");
    }

    @Test
    void addsActiveTime() {
        assertEquals(0, RegularStore.getActiveTime("1"));
        assertTrue(RegularStore.getMostActive().isEmpty());
        assertEquals(1000, RegularStore.addActiveTime("1", "Anna", 1000));
        assertEquals(1500, RegularStore.addActiveTime("1", "Anna neu", 500));
        RegularStore.addActiveTime("2", "Ben", 1200);
        assertEquals(1500, RegularStore.getActiveTime("1"));
        assertEquals(new RegularStore.TopEntry("Anna neu", 1500), RegularStore.getMostActive().orElseThrow());
    }

    @Test
    void writesLogsAndMemberCount() {
        LogStore.insert("INFO", "etwas ist passiert", "123");
        MemberCountStore.save(42);
        assertEquals("etwas ist passiert", Database.queryFirst("SELECT inhalt FROM logs WHERE info = '123'", row -> row.getString(1)).orElseThrow());
        assertEquals(42, Database.queryFirst("SELECT anzahl FROM mitgliederzahl", row -> row.getInt(1)).orElseThrow());
    }

    @Test
    void storesSurveys() throws SurveyParser.FormatException {
        Survey survey = survey(true, Instant.now().plusSeconds(60));
        SurveyStore.insert(survey);
        assertEquals(survey, SurveyStore.find(survey.id()).orElseThrow());
        assertTrue(SurveyStore.find("gibt es nicht").isEmpty());

        SurveyStore.setMessageId(survey.id(), "77");
        assertEquals("77", SurveyStore.findOpen().getFirst().messageId());
        assertTrue(SurveyStore.findDue(Instant.now()).isEmpty());
        assertEquals(1, SurveyStore.findDue(Instant.now().plusSeconds(120)).size());
        assertTrue(SurveyStore.findRecentlyClosed(5).isEmpty());

        Survey closed = SurveyStore.close(survey.id()).orElseThrow();
        assertNotNull(closed.closedAt());
        assertNull(closed.salt(), "danach lässt sich keine Antwort mehr zuordnen");
        assertTrue(SurveyStore.close(survey.id()).isEmpty(), "nur einmal");
        assertTrue(SurveyStore.findOpen().isEmpty());
        assertEquals(1, SurveyStore.findRecentlyClosed(5).size());
    }

    @Test
    void storesOneAnswerPerMember() throws SurveyParser.FormatException {
        Survey survey = survey(false, Instant.now().plusSeconds(60));
        SurveyStore.insert(survey);
        Survey.Answer first = new Survey.Answer("200", "Anna", List.of(List.of("Leute", "Zitat \" und \\ 😀\nneue Zeile"), List.of(), List.of("5")));
        Survey.Answer changed = new Survey.Answer("200", "Anna", List.of(List.of("Events"), List.of("Fr"), List.of()));
        SurveyStore.saveAnswer(survey.id(), first);
        assertEquals(first, SurveyStore.findAnswer(survey.id(), "200").orElseThrow());
        SurveyStore.saveAnswer(survey.id(), changed);
        SurveyStore.saveAnswer(survey.id(), new Survey.Answer("100", null, first.values()));
        assertEquals(2, SurveyStore.countAnswers(survey.id()));
        assertEquals(List.of("100", "200"), SurveyStore.findAnswers(survey.id()).stream().map(Survey.Answer::participantKey).toList());
        assertEquals(changed, SurveyStore.findAnswer(survey.id(), "200").orElseThrow());

        assertTrue(SurveyStore.deleteAnswer(survey.id(), "200"));
        assertFalse(SurveyStore.deleteAnswer(survey.id(), "200"));
        SurveyStore.delete(survey.id());
        assertEquals(0, SurveyStore.countAnswers(survey.id()), "Antworten verschwinden mit der Umfrage");
        assertThrows(Database.DatabaseException.class, () -> SurveyStore.saveAnswer(survey.id(), first), "keine Antwort ohne Umfrage");
    }
}
