package xyz.jupp.discord.utils;

import org.jetbrains.annotations.NotNull;

public final class TextUtil {
    private TextUtil() {}

    /** Kürzt auf höchstens maxLength Zeichen, mit "…" am Ende. Schneidet nie mitten durch ein Emoji. */
    @NotNull
    public static String shorten(@NotNull String text, int maxLength) {
        return text.length() <= maxLength ? text : cut(text, maxLength - 1).stripTrailing() + "…";
    }

    /** Schneidet nach höchstens maxLength Zeichen ab, ohne ein Emoji zu halbieren. */
    @NotNull
    public static String cut(@NotNull String text, int maxLength) {
        if (text.length() <= maxLength) return text;
        return text.substring(0, Character.isHighSurrogate(text.charAt(maxLength - 1)) ? maxLength - 1 : maxLength);
    }
}
