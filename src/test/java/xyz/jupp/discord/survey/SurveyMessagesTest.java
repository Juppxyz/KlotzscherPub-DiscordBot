package xyz.jupp.discord.survey;

import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.modals.Modal;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

/** JDA prüft beim Bauen die Grenzen von Discord und wirft, wenn etwas zu lang ist. */
class SurveyMessagesTest {

    private static final String ID = "665f1f77bcf86cd799439011";

    private static Survey survey(List<SurveyQuestion> questions, String title, String intro, boolean open) {
        Instant end = Instant.now().plus(open ? 1 : -1, ChronoUnit.DAYS);
        return new Survey(ID, "1", "2", "3", "J".repeat(32), title, intro, questions, true, Survey.newSalt(), end, open ? null : end);
    }

    /** Das Größte, was sich eintippen lässt, mit Zeichen, die beim Escapen doppelt so lang werden */
    private static Survey biggestSurvey(boolean open) {
        List<String> options = IntStream.range(0, SurveyParser.MAX_OPTIONS)
                .mapToObj(i -> String.format("%03d", i) + "*".repeat(SurveyParser.MAX_OPTION_LENGTH - 3)).toList();
        List<SurveyQuestion> questions = List.of(
                new SurveyQuestion("_".repeat(100), 10, List.of()), new SurveyQuestion("*".repeat(100), 1, List.of()),
                new SurveyQuestion("~".repeat(100), 10, options), new SurveyQuestion("|".repeat(100), 1, options),
                new SurveyQuestion("`".repeat(100), 1, List.of("1", "2", "3", "4", "5")));
        return survey(questions, "T".repeat(SurveyMessages.MAX_TITLE_LENGTH), "*".repeat(SurveyMessages.MAX_INTRO_LENGTH), open);
    }

    @Test
    void biggestSurveyFitsIntoCardAndForm() {
        for (boolean open : new boolean[]{true, false}) {
            Survey survey = biggestSurvey(open);
            assertTrue(SurveyMessages.surveyCard(survey, 1234).getLength() <= MessageEmbed.EMBED_MAX_LENGTH_BOT);
            assertFalse(SurveyMessages.surveyButtons(survey).getButtons().isEmpty());
            assertEquals(2, SurveyMessages.manageButtons(survey).size());
        }
        Survey survey = biggestSurvey(true);
        List<List<String>> previous = List.of(java.util.Collections.nCopies(20, "x".repeat(300)), List.of("y".repeat(2000)),
                survey.questions().get(2).options(), List.of(survey.questions().get(3).options().get(7)), List.of("4", "gibt es nicht"));
        Modal form = SurveyMessages.answerForm(survey, previous);
        assertEquals(5, form.getComponents().size());
        assertNotNull(form.toData());
        assertNotNull(SurveyMessages.answerForm(survey, null).toData());
    }

    @Test
    void biggestResultFitsIntoOneCard() {
        Survey survey = biggestSurvey(false);
        List<Survey.Answer> answers = new ArrayList<>();
        for (int member = 0; member < 50; member++) {
            String prefix = member + "-";
            answers.add(new Survey.Answer("m" + member, null, List.of(
                    IntStream.range(0, 10).mapToObj(i -> prefix + i + "*".repeat(290)).toList(), List.of(prefix + "_".repeat(990)),
                    survey.questions().get(2).options().subList(0, 10), List.of(survey.questions().get(3).options().getFirst()), List.of("3"))));
        }
        SurveyResults results = new SurveyResults(survey, answers);
        MessageEmbed card = SurveyMessages.resultCard(results);
        assertEquals(5, card.getFields().size());
        assertTrue(card.getLength() <= MessageEmbed.EMBED_MAX_LENGTH_BOT, "Länge " + card.getLength());
        assertTrue(card.getFields().getFirst().getValue().contains("weitere in der Datei"));
        assertEquals(2, SurveyMessages.resultFiles(results).size());
    }

    @Test
    void draftFormsWorkForAllTemplatesAndReuse() {
        for (SurveyDraft.Template template : SurveyDraft.Template.values()) {
            assertEquals(5, SurveyMessages.draftForm(SurveyDraft.fromTemplate("x", "1", template)).getComponents().size());
        }
        assertNotNull(SurveyMessages.draftForm(SurveyDraft.fromSurvey("x", "1", survey(
                List.of(new SurveyQuestion("Was?", 1, List.of("a", "b"))), "Titel", "", false))).toData());
    }

    @Test
    void anonymousResultsAreOnlyOfferedAfterTheEnd() {
        assertFalse(SurveyMessages.manageButtons(biggestSurvey(true)).toString().contains("Zwischenstand"));
        assertTrue(SurveyMessages.manageButtons(biggestSurvey(false)).toString().contains("Ergebnis ansehen"));
    }

    @Test
    void linksStayClickableAndOtherTextIsEscaped() {
        assertEquals("\\*wow\\* https://example.org/just_enough_items \\_x\\_", SurveyMessages.escape("*wow* https://example.org/just_enough_items\n_x_"));
    }

    @Test
    void componentIdsCanBeReadBack() {
        for (SurveyAction action : SurveyAction.values()) {
            assertEquals(new SurveyAction.Target(action, ID), SurveyAction.parse(action.id(ID)).orElseThrow());
        }
        assertTrue(SurveyAction.parse("etwas:anderes:1").isEmpty());
        assertTrue(SurveyAction.parse("umfrage:unbekannt:1").isEmpty());
        assertTrue(SurveyAction.parse("umfrage").isEmpty());
    }

    @Test
    void anonymousKeysHideTheMemberButStayStable() {
        Survey survey = biggestSurvey(true);
        String key = survey.participantKey("213669319358283777");
        assertEquals(key, survey.participantKey("213669319358283777"));
        assertNotEquals(key, survey.participantKey("213669319358283778"));
        assertFalse(key.contains("213669319358283777"));
        assertNotEquals(key, biggestSurvey(true).participantKey("213669319358283777"), "in jeder Umfrage ein anderer Schlüssel");
    }
}
