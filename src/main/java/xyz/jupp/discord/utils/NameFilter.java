package xyz.jupp.discord.utils;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Hält ein paar eindeutig böse Wörter aus den Namen heraus. Bewusst kurz und einfach: Ein Treffer beim Beitritt
 * führt zum Kick, deshalb rutscht lieber mal ein verschleierter Name durch, als dass "Thore" oder "Nigar" fliegt.
 *
 * <p>Neue Wörter gehören in genau eine der drei Listen:
 * <ul>
 *     <li>{@link #WHOLE_WORDS}: nur als ganzes Wort. Für kurze Wörter, die in normalen Namen stecken
 *         ("Thure" enthält "hure", "Therapist" enthält "rapist").</li>
 *     <li>{@link #EDGE_WORDS}: nur am Anfang oder Ende eines Wortes ("koeniggerhard" bleibt erlaubt).</li>
 *     <li>{@link #ANYWHERE}: überall im Wort. Nur für Wörter, die in keinem normalen Namen vorkommen.</li>
 * </ul>
 */
public final class NameFilter {
    private NameFilter() {}

    static final List<String> WHOLE_WORDS = List.of(
            "hure", "huren", "whore", "cunt", "rape", "rapist", "neger");

    static final List<String> EDGE_WORDS = List.of("nigger", "nigga");

    static final List<String> ANYWHERE = List.of(
            "hitler", "siegheil", "holocaust", "judensau",
            "vergewaltig", "kinderficker", "kinderschänder",
            "hurensohn", "hurrensohn", "hurensöhn", "missgeburt", "fotze", "schwuchtel", "faggot");

    /** Normale englische Wörter, die ein Listenwort enthalten. */
    private static final List<String> HARMLESS = List.of("snigger", "niggard");

    /** Ab dieser Länge wird auch über Leerzeichen hinweg gesucht ("Sieg Heil"). */
    private static final int JOINED_MIN_LENGTH = 8;

    private static final String SPECIAL_CHARS = "[^\\p{L}\\p{N}@$]+";
    /** "BigCunt" → Big, Cunt; "xXHureXx" → x, X, Hure, Xx */
    private static final String CASE_CHANGE = "(?<=\\p{Ll})(?=\\p{Lu})|(?<=\\p{Lu})(?=\\p{Lu}\\p{Ll})";

    /** Nickname, auf den ein unerwünschter Nickname zurückgesetzt wird. */
    public static final String NEUTRAL_NICKNAME = "Gast";

    /** @return das gefundene unerwünschte Wort, oder leer, wenn der Name in Ordnung ist */
    public static Optional<String> findBadWord(@NotNull String name) {
        String cleaned = Normalizer.normalize(name, Normalizer.Form.NFKC)
                .replaceAll("\\p{Cf}", "") // unsichtbare Zeichen
                // "H i t l e r" und "H.i.t.l.e.r" zusammenziehen
                .replaceAll("(?<![\\p{L}\\p{N}])(\\p{L})[^\\p{L}\\p{N}]+(?=\\p{L}(?![\\p{L}\\p{N}]))", "$1");

        for (String word : cleaned.split(SPECIAL_CHARS)) {
            Optional<String> found = check(word); // im Ganzen, damit "HiTlEr" auffällt
            if (found.isPresent()) return found;
            for (String part : word.split(CASE_CHANGE)) {
                found = check(part);
                if (found.isPresent()) return found;
            }
        }

        String joined = lettersOnly(leetToLetters(cleaned));
        return ANYWHERE.stream().filter(bad -> bad.length() >= JOINED_MIN_LENGTH && joined.contains(bad)).findFirst();
    }

    private static Optional<String> check(String word) {
        Optional<String> found = checkLetters(lettersOnly(leetToLetters(word)));   // h1tler → hitler
        return found.isPresent() ? found : checkLetters(trimNonLetters(word));     // hure123 → hure
    }

    private static Optional<String> checkLetters(String word) {
        for (String bad : WHOLE_WORDS) {
            if (word.equals(bad) || word.equals(bad + "s")) return Optional.of(bad);
        }
        for (String bad : ANYWHERE) {
            if (word.contains(bad)) return Optional.of(bad);
        }
        if (HARMLESS.stream().anyMatch(word::contains)) return Optional.empty();
        for (String bad : EDGE_WORDS) {
            if (word.startsWith(bad) || word.endsWith(bad)) return Optional.of(bad);
        }
        return Optional.empty();
    }

    /**
     * @param oldNickname der Nickname vor der Änderung (null = keiner)
     * @param accountName der Account-Name, den Discord ohne Nickname anzeigt
     * @return der alte Nickname, wenn er in Ordnung ist; sonst null (Account-Name anzeigen), wenn der in Ordnung
     *         ist; sonst {@link #NEUTRAL_NICKNAME}
     */
    @Nullable
    public static String fallbackNickname(@Nullable String oldNickname, @NotNull String accountName) {
        if (oldNickname != null && findBadWord(oldNickname).isEmpty()) return oldNickname;
        return findBadWord(accountName).isEmpty() ? null : NEUTRAL_NICKNAME;
    }

    /** Ziffern als Buchstaben gelesen */
    private static String leetToLetters(String word) {
        return word.toLowerCase(Locale.ROOT)
                .replace('0', 'o').replace('1', 'i').replace('3', 'e').replace('4', 'a')
                .replace('5', 's').replace('7', 't').replace('@', 'a').replace('$', 's');
    }

    private static String lettersOnly(String word) {
        return word.replaceAll("\\P{L}", "");
    }

    /** Zahlen nur am Rand weglassen: Mitten im Wort bleiben sie stehen, sonst würde aus "Hu5re" ein Treffer. */
    private static String trimNonLetters(String word) {
        return word.toLowerCase(Locale.ROOT).replaceAll("^\\P{L}+|\\P{L}+$", "");
    }
}
