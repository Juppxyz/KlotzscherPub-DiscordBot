package xyz.jupp.discord.database;

import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.FindOneAndUpdateOptions;
import com.mongodb.client.model.Indexes;
import com.mongodb.client.model.ReplaceOptions;
import com.mongodb.client.model.ReturnDocument;
import com.mongodb.client.model.Sorts;
import com.mongodb.client.model.Updates;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.jetbrains.annotations.NotNull;
import xyz.jupp.discord.survey.Survey;
import xyz.jupp.discord.survey.SurveyQuestion;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Optional;

import static com.mongodb.client.model.Filters.and;
import static com.mongodb.client.model.Filters.eq;
import static com.mongodb.client.model.Filters.lte;
import static com.mongodb.client.model.Filters.ne;

/**
 * Fragebögen und ihre Antworten. (Die alte Collection "surveys" enthielt nur Nachrichten-IDs und wird nicht mehr benutzt.)
 */
public final class SurveyCollection {
    private SurveyCollection() {}

    private static MongoCollection<Document> surveys() {
        return MongoDB.getInstance().getDatabase().getCollection("umfragen");
    }

    private static MongoCollection<Document> answers() {
        return MongoDB.getInstance().getDatabase().getCollection("umfrage_antworten");
    }

    public static void createIndexes() {
        answers().createIndex(Indexes.ascending("umfrage"));
    }

    @NotNull
    public static String newId() {
        return new ObjectId().toHexString();
    }

    public static void insert(@NotNull Survey survey) {
        surveys().insertOne(toDocument(survey));
    }

    public static Optional<Survey> find(@NotNull String id) {
        return Optional.ofNullable(surveys().find(eq("_id", id)).first()).map(SurveyCollection::toSurvey);
    }

    public static void setMessageId(@NotNull String id, @NotNull String messageId) {
        surveys().updateOne(eq("_id", id), Updates.set("message_id", messageId));
    }

    /** Alle noch nicht beendeten Umfragen, die zuerst endende zuerst */
    public static List<Survey> findOpen() {
        return surveys().find(eq("beendet", null)).sort(Sorts.ascending("endet"))
                .map(SurveyCollection::toSurvey).into(new ArrayList<>());
    }

    public static List<Survey> findRecentlyClosed(int limit) {
        return surveys().find(ne("beendet", null)).sort(Sorts.descending("beendet")).limit(limit)
                .map(SurveyCollection::toSurvey).into(new ArrayList<>());
    }

    /** Nicht beendete Umfragen, deren Laufzeit vorbei ist */
    public static List<Survey> findDue(@NotNull Instant now) {
        return surveys().find(and(eq("beendet", null), lte("endet", Date.from(now))))
                .map(SurveyCollection::toSurvey).into(new ArrayList<>());
    }

    /**
     * Beendet die Umfrage und löscht dabei den Schlüssel, mit dem sich anonyme Antworten zuordnen ließen.
     * @return die beendete Umfrage; leer, wenn sie schon beendet war
     */
    public static Optional<Survey> close(@NotNull String id) {
        Document closed = surveys().findOneAndUpdate(
                and(eq("_id", id), eq("beendet", null)),
                Updates.combine(Updates.set("beendet", new Date()), Updates.unset("salt")),
                new FindOneAndUpdateOptions().returnDocument(ReturnDocument.AFTER));
        return Optional.ofNullable(closed).map(SurveyCollection::toSurvey);
    }

    public static void delete(@NotNull String id) {
        answers().deleteMany(eq("umfrage", id));
        surveys().deleteOne(eq("_id", id));
    }


    /**
     * Speichert die Antwort eines Mitglieds, eine frühere wird ersetzt. Die _id ist fest vorgegeben: Sie sorgt dafür,
     * dass jeder nur einmal zählt, und eine automatische ObjectId würde den Zeitpunkt der Antwort verraten.
     */
    public static void saveAnswer(@NotNull String surveyId, @NotNull Survey.Answer answer) {
        String id = answerId(surveyId, answer.participantKey());
        Document document = new Document("_id", id)
                .append("umfrage", surveyId)
                .append("teilnehmer", answer.participantKey())
                .append("antworten", answer.values());
        if (answer.name() != null) document.append("name", answer.name());
        answers().replaceOne(eq("_id", id), document, new ReplaceOptions().upsert(true));
    }

    public static Optional<Survey.Answer> findAnswer(@NotNull String surveyId, @NotNull String participantKey) {
        return Optional.ofNullable(answers().find(eq("_id", answerId(surveyId, participantKey))).first())
                .map(SurveyCollection::toAnswer);
    }

    /** @return true, wenn es eine Antwort gab */
    public static boolean deleteAnswer(@NotNull String surveyId, @NotNull String participantKey) {
        return answers().deleteOne(eq("_id", answerId(surveyId, participantKey))).getDeletedCount() > 0;
    }

    public static List<Survey.Answer> findAnswers(@NotNull String surveyId) {
        return answers().find(eq("umfrage", surveyId)).map(SurveyCollection::toAnswer).into(new ArrayList<>());
    }

    public static long countAnswers(@NotNull String surveyId) {
        return answers().countDocuments(eq("umfrage", surveyId));
    }

    private static String answerId(String surveyId, String participantKey) {
        return surveyId + ":" + participantKey;
    }


    private static Document toDocument(Survey survey) {
        List<Document> questions = survey.questions().stream()
                .map(q -> new Document("frage", q.text()).append("max", q.maxAnswers()).append("auswahl", q.options()))
                .toList();
        Document document = new Document("_id", survey.id())
                .append("channel_id", survey.channelId())
                .append("message_id", survey.messageId())
                .append("ersteller_id", survey.creatorId())
                .append("ersteller_name", survey.creatorName())
                .append("titel", survey.title())
                .append("einleitung", survey.intro())
                .append("fragen", questions)
                .append("anonym", survey.anonymous())
                .append("endet", Date.from(survey.endsAt()))
                .append("beendet", survey.closedAt() == null ? null : Date.from(survey.closedAt()));
        if (survey.salt() != null) document.append("salt", survey.salt());
        return document;
    }

    private static Survey toSurvey(Document document) {
        List<SurveyQuestion> questions = document.getList("fragen", Document.class).stream()
                .map(q -> new SurveyQuestion(q.getString("frage"), q.getInteger("max"), q.getList("auswahl", String.class)))
                .toList();
        Date closed = document.getDate("beendet");
        return new Survey(document.getString("_id"), document.getString("channel_id"), document.getString("message_id"),
                document.getString("ersteller_id"), document.getString("ersteller_name"),
                document.getString("titel"), document.getString("einleitung"), questions,
                document.getBoolean("anonym", true), document.getString("salt"),
                document.getDate("endet").toInstant(), closed == null ? null : closed.toInstant());
    }

    private static Survey.Answer toAnswer(Document document) {
        List<List<String>> values = new ArrayList<>();
        for (Object entries : document.getList("antworten", Object.class)) {
            values.add(((List<?>) entries).stream().map(String::valueOf).toList());
        }
        return new Survey.Answer(document.getString("teilnehmer"), document.getString("name"), values);
    }
}
