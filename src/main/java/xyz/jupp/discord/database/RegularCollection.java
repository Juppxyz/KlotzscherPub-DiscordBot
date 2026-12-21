package xyz.jupp.discord.database;

import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.FindOneAndUpdateOptions;
import com.mongodb.client.model.ReturnDocument;
import com.mongodb.client.model.Updates;
import org.bson.Document;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import xyz.jupp.discord.log.LoggerUtil;

import java.util.Optional;

import static com.mongodb.client.model.Filters.eq;

/** Collection "stammkunden": je Mitglied die aufsummierte aktive Sprachzeit in Millisekunden. */
public final class RegularCollection {
    private RegularCollection() {}

    // logger
    private final static LoggerUtil log = new LoggerUtil(RegularCollection.class.getSimpleName());

    public record TopEntry(String memberName, long activeTime) {}

    private static MongoCollection<Document> collection() {
        return MongoDB.getInstance().getDatabase().getCollection("stammkunden");
    }

    /**
     * Addiert Zeit atomar auf (und legt das Mitglied bei Bedarf an).
     * @return die neue Gesamtzeit in Millisekunden
     */
    public static long addActiveTime(@NotNull String memberId, @NotNull String memberName, long deltaMillis) {
        Document after = collection().findOneAndUpdate(
                eq("member_id", memberId),
                Updates.combine(Updates.inc("active_time", deltaMillis), Updates.set("member_name", memberName)),
                new FindOneAndUpdateOptions().upsert(true).returnDocument(ReturnDocument.AFTER));
        long total = after == null ? deltaMillis : toLong(after.get("active_time"));
        log.log("added active_time (+" + deltaMillis + " = " + total + ")", memberId);
        return total;
    }

    /** @return die gespeicherte Gesamtzeit in Millisekunden, 0 wenn unbekannt */
    public static long getActiveTime(@NotNull String memberId) {
        Document document = collection().find(eq("member_id", memberId)).first();
        return document == null ? 0 : toLong(document.get("active_time"));
    }

    public static Optional<TopEntry> getMostActive() {
        Document document = collection().find().sort(new Document("active_time", -1)).limit(1).first();
        if (document == null) return Optional.empty();
        String name = document.getString("member_name");
        return Optional.of(new TopEntry(name == null ? "Unbekannt" : name, toLong(document.get("active_time"))));
    }

    /** Ältere Dokumente können active_time als Int32, Int64 oder Double enthalten. */
    static long toLong(@Nullable Object value) {
        if (value instanceof Number number) return number.longValue();
        if (value instanceof String string) {
            try {
                return Long.parseLong(string.trim());
            } catch (NumberFormatException ignored) {
                return 0;
            }
        }
        return 0;
    }
}
