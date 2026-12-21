package xyz.jupp.discord.database;

import net.dv8tion.jda.api.utils.data.DataArray;
import net.dv8tion.jda.api.utils.data.DataObject;
import org.jetbrains.annotations.NotNull;
import xyz.jupp.discord.log.LoggerUtil;
import xyz.jupp.discord.survey.Survey;
import xyz.jupp.discord.survey.SurveyQuestion;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Tabellen "umfragen" und "umfrage_antworten". */
public final class SurveyStore {
    private SurveyStore() {}

    private static final LoggerUtil log = new LoggerUtil(SurveyStore.class.getSimpleName());

    @NotNull
    public static String newId() {
        return UUID.randomUUID().toString();
    }

    public static void insert(@NotNull Survey survey) {
        Database.update("""
                INSERT INTO umfragen (id, channel_id, message_id, ersteller_id, ersteller_name, titel, einleitung, fragen,
                                      anonym, salt, endet, beendet)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?)""",
                survey.id(), survey.channelId(), survey.messageId(), survey.creatorId(), survey.creatorName(),
                survey.title(), survey.intro(), questionsToJson(survey.questions()),
                survey.anonymous(), survey.salt(), survey.endsAt(), survey.closedAt());
    }

    public static Optional<Survey> find(@NotNull String id) {
        return Database.queryFirst("SELECT * FROM umfragen WHERE id = ?", SurveyStore::toSurvey, id);
    }

    public static void setMessageId(@NotNull String id, @NotNull String messageId) {
        Database.update("UPDATE umfragen SET message_id = ? WHERE id = ?", messageId, id);
    }

    /** Alle noch nicht beendeten Umfragen, die zuerst endende zuerst */
    public static List<Survey> findOpen() {
        return Database.query("SELECT * FROM umfragen WHERE beendet IS NULL ORDER BY endet", SurveyStore::toSurvey);
    }

    public static List<Survey> findRecentlyClosed(int limit) {
        return Database.query("SELECT * FROM umfragen WHERE beendet IS NOT NULL ORDER BY beendet DESC LIMIT ?",
                SurveyStore::toSurvey, limit);
    }

    /** Nicht beendete Umfragen, deren Laufzeit vorbei ist */
    public static List<Survey> findDue(@NotNull Instant now) {
        return Database.query("SELECT * FROM umfragen WHERE beendet IS NULL AND endet <= ? ORDER BY endet",
                SurveyStore::toSurvey, now);
    }

    /**
     * Beendet die Umfrage und löscht dabei den Schlüssel, mit dem sich anonyme Antworten zuordnen ließen.
     * @return die beendete Umfrage; leer, wenn sie schon beendet war
     */
    public static Optional<Survey> close(@NotNull String id) {
        Optional<Survey> closed = Database.queryFirst(
                "UPDATE umfragen SET beendet = now(), salt = NULL WHERE id = ? AND beendet IS NULL RETURNING *", SurveyStore::toSurvey, id);
        if (closed.isPresent()) eraseOldVersions();
        return closed;
    }

    /** PostgreSQL behält geänderte Zeilen erst einmal in der alten Fassung, also auch den gelöschten Schlüssel. */
    private static void eraseOldVersions() {
        try {
            Database.update("VACUUM FULL umfragen");
        } catch (Database.DatabaseException e) {
            log.warn("could not clean up closed survey: " + e.getMessage());
        }
    }

    /** Löscht die Umfrage mit allen Antworten. */
    public static void delete(@NotNull String id) {
        Database.update("DELETE FROM umfragen WHERE id = ?", id);
    }


    /** Speichert die Antwort eines Mitglieds, eine frühere wird ersetzt. */
    public static void saveAnswer(@NotNull String surveyId, @NotNull Survey.Answer answer) {
        Database.update("""
                INSERT INTO umfrage_antworten (umfrage_id, teilnehmer, name, antworten) VALUES (?, ?, ?, ?::jsonb)
                ON CONFLICT (umfrage_id, teilnehmer) DO UPDATE SET name = EXCLUDED.name, antworten = EXCLUDED.antworten""",
                surveyId, answer.participantKey(), answer.name(), answersToJson(answer.values()));
    }

    public static Optional<Survey.Answer> findAnswer(@NotNull String surveyId, @NotNull String participantKey) {
        return Database.queryFirst("SELECT * FROM umfrage_antworten WHERE umfrage_id = ? AND teilnehmer = ?",
                SurveyStore::toAnswer, surveyId, participantKey);
    }

    /** @return true, wenn es eine Antwort gab */
    public static boolean deleteAnswer(@NotNull String surveyId, @NotNull String participantKey) {
        return Database.update("DELETE FROM umfrage_antworten WHERE umfrage_id = ? AND teilnehmer = ?", surveyId, participantKey) > 0;
    }

    /** Sortiert nach Teilnehmer-Schlüssel, nicht nach Eingang: Der würde bei anonymen Umfragen etwas verraten. */
    public static List<Survey.Answer> findAnswers(@NotNull String surveyId) {
        return Database.query("SELECT * FROM umfrage_antworten WHERE umfrage_id = ? ORDER BY teilnehmer", SurveyStore::toAnswer, surveyId);
    }

    public static long countAnswers(@NotNull String surveyId) {
        return Database.queryFirst("SELECT count(*) FROM umfrage_antworten WHERE umfrage_id = ?", row -> row.getLong(1), surveyId)
                .orElse(0L);
    }


    private static Survey toSurvey(ResultSet row) throws SQLException {
        return new Survey(row.getString("id"), row.getString("channel_id"), row.getString("message_id"),
                row.getString("ersteller_id"), row.getString("ersteller_name"),
                row.getString("titel"), row.getString("einleitung"), questionsFromJson(row.getString("fragen")),
                row.getBoolean("anonym"), row.getString("salt"),
                Database.instant(row, "endet"), Database.instant(row, "beendet"));
    }

    private static Survey.Answer toAnswer(ResultSet row) throws SQLException {
        return new Survey.Answer(row.getString("teilnehmer"), row.getString("name"), answersFromJson(row.getString("antworten")));
    }

    static String questionsToJson(List<SurveyQuestion> questions) {
        DataArray json = DataArray.empty();
        for (SurveyQuestion question : questions) {
            json.add(DataObject.empty().put("frage", question.text()).put("max", question.maxAnswers())
                    .put("auswahl", DataArray.fromCollection(question.options())));
        }
        return json.toString();
    }

    static List<SurveyQuestion> questionsFromJson(String json) {
        return DataArray.fromJson(json).stream(DataArray::getObject)
                .map(question -> new SurveyQuestion(question.getString("frage"), question.getInt("max"),
                        question.getArray("auswahl").stream(DataArray::getString).toList()))
                .toList();
    }

    static String answersToJson(List<List<String>> answers) {
        DataArray json = DataArray.empty();
        for (List<String> entries : answers) json.add(DataArray.fromCollection(entries));
        return json.toString();
    }

    static List<List<String>> answersFromJson(String json) {
        return DataArray.fromJson(json).stream(DataArray::getArray)
                .map(entries -> entries.stream(DataArray::getString).toList())
                .toList();
    }
}
