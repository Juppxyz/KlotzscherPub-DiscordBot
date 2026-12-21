package xyz.jupp.discord.database;

import org.junit.jupiter.api.Test;
import xyz.jupp.discord.survey.SurveyQuestion;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SurveyStoreJsonTest {

    private static final String NASTY = "Anführung \" Backslash \\ Umbruch\nEmoji 😀 Klammern [{]} '; DROP TABLE umfragen; --";

    @Test
    void questionsSurviveTheRoundTrip() {
        List<SurveyQuestion> questions = List.of(new SurveyQuestion(NASTY, 5, List.of()), new SurveyQuestion("Tag?", 2, List.of("Fr", NASTY)));
        assertEquals(questions, SurveyStore.questionsFromJson(SurveyStore.questionsToJson(questions)));
    }

    @Test
    void answersSurviveTheRoundTrip() {
        List<List<String>> answers = List.of(List.of("Leute", NASTY), List.of(), List.of("Sa"));
        assertEquals(answers, SurveyStore.answersFromJson(SurveyStore.answersToJson(answers)));
    }
}
