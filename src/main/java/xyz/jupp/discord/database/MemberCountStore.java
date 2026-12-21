package xyz.jupp.discord.database;

/** Tabelle "mitgliederzahl": Verlauf der Mitgliederzahl. */
public final class MemberCountStore {
    private MemberCountStore() {}

    public static void save(int amount) {
        Database.update("INSERT INTO mitgliederzahl (anzahl) VALUES (?)", amount);
    }
}
