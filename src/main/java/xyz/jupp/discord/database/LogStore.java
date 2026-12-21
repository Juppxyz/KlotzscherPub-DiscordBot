package xyz.jupp.discord.database;

import org.jetbrains.annotations.NotNull;

/** Tabelle "logs": was der Bot fachlich getan hat. */
public final class LogStore {
    private LogStore() {}

    public static boolean isAvailable() {
        return Database.isConnected();
    }

    public static void insert(@NotNull String type, @NotNull String content, @NotNull String info) {
        Database.update("INSERT INTO logs (typ, inhalt, info) VALUES (?, ?, ?)", type, content, info);
    }
}
