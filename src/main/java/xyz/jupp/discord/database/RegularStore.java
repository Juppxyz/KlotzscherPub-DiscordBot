package xyz.jupp.discord.database;

import org.jetbrains.annotations.NotNull;
import xyz.jupp.discord.log.LoggerUtil;

import java.util.Optional;

/** Tabelle "stammkunden": je Mitglied die aufsummierte aktive Sprachzeit in Millisekunden. */
public final class RegularStore {
    private RegularStore() {}

    // logger
    private final static LoggerUtil log = new LoggerUtil(RegularStore.class.getSimpleName());

    public record TopEntry(String memberName, long activeTime) {}

    /**
     * Addiert Zeit atomar auf (und legt das Mitglied bei Bedarf an).
     * @return die neue Gesamtzeit in Millisekunden
     */
    public static long addActiveTime(@NotNull String memberId, @NotNull String memberName, long deltaMillis) {
        long total = Database.queryFirst("""
                INSERT INTO stammkunden (member_id, member_name, active_time) VALUES (?, ?, ?)
                ON CONFLICT (member_id) DO UPDATE
                    SET active_time = stammkunden.active_time + EXCLUDED.active_time, member_name = EXCLUDED.member_name
                RETURNING active_time""", row -> row.getLong(1), memberId, memberName, deltaMillis).orElseThrow();
        log.log("added active_time (+" + deltaMillis + " = " + total + ")", memberId);
        return total;
    }

    /** @return die gespeicherte Gesamtzeit in Millisekunden, 0 wenn unbekannt */
    public static long getActiveTime(@NotNull String memberId) {
        return Database.queryFirst("SELECT active_time FROM stammkunden WHERE member_id = ?", row -> row.getLong(1), memberId)
                .orElse(0L);
    }

    public static Optional<TopEntry> getMostActive() {
        return Database.queryFirst("SELECT member_name, active_time FROM stammkunden ORDER BY active_time DESC LIMIT 1",
                row -> new TopEntry(row.getString(1), row.getLong(2)));
    }
}
