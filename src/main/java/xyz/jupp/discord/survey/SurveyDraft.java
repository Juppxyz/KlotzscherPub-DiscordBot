package xyz.jupp.discord.survey;

import org.jetbrains.annotations.NotNull;

import java.util.stream.Collectors;

/** Ein noch nicht veröffentlichter Fragebogen, so wie er im Formular steht. */
public record SurveyDraft(@NotNull String id, @NotNull String creatorId, @NotNull String title, @NotNull String intro,
                          @NotNull String questions, boolean anonymous, int days) {

    public static final int DEFAULT_DAYS = 7;

    /** Vorlagen für /umfrage fragebogen */
    public enum Template {
        FEEDBACK("Feedback-Runde", "Was läuft gut, was nervt, was wünschst du dir?", """
                5 Positive Dinge
                5 Negative Dinge
                2 Mod-Wünsche
                1 Genereller Wunsch (alles Mögliche)"""),
        SPIELEABEND("Spieleabend", "Wann und was spielen wir?", """
                3 Wann hast du Zeit? Fr | Sa | So
                1 Ab wann? 18 Uhr | 19 Uhr | 20 Uhr | 21 Uhr
                3 Welche Spiele?"""),
        LEER("Leeres Formular", "", "");

        public final String title;
        private final String intro;
        private final String questions;

        Template(String title, String intro, String questions) {
            this.title = title;
            this.intro = intro;
            this.questions = questions;
        }
    }

    @NotNull
    public static SurveyDraft fromTemplate(@NotNull String id, @NotNull String creatorId, @NotNull Template template) {
        return new SurveyDraft(id, creatorId, template == Template.LEER ? "" : template.title, template.intro,
                template.questions, true, DEFAULT_DAYS);
    }

    /** "Nochmal starten": gleiche Fragen, neue Runde */
    @NotNull
    public static SurveyDraft fromSurvey(@NotNull String id, @NotNull String creatorId, @NotNull Survey survey) {
        String questions = survey.questions().stream().map(SurveyQuestion::toInput).collect(Collectors.joining("\n"));
        return new SurveyDraft(id, creatorId, survey.title(), survey.intro(), questions, survey.anonymous(), DEFAULT_DAYS);
    }
}
