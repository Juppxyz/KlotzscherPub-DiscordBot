package xyz.jupp.discord.survey;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;

/**
 * Ein veröffentlichter Fragebogen.
 *
 * @param messageId Nachricht mit dem Teilnehmen-Button; null, solange sie noch nicht gesendet ist
 * @param salt      Zufallswert, aus dem bei anonymen Umfragen die Teilnehmer-Schlüssel entstehen. Wird beim Beenden
 *                  gelöscht, danach lässt sich keine Antwort mehr einem Mitglied zuordnen.
 * @param closedAt  null, solange die Umfrage läuft
 */
public record Survey(@NotNull String id, @NotNull String channelId, @Nullable String messageId,
                     @NotNull String creatorId, @NotNull String creatorName,
                     @NotNull String title, @NotNull String intro, @NotNull List<SurveyQuestion> questions,
                     boolean anonymous, @Nullable String salt,
                     @NotNull Instant endsAt, @Nullable Instant closedAt) {

    public Survey {
        questions = List.copyOf(questions);
    }

    /** Eine Antwort auf den ganzen Fragebogen: je Frage die Liste der Einträge. */
    public record Answer(@NotNull String participantKey, @Nullable String name, @NotNull List<List<String>> values) {
        public boolean isEmpty() {
            return values.stream().allMatch(List::isEmpty);
        }
    }

    public boolean isOpen() {
        return closedAt == null && Instant.now().isBefore(endsAt);
    }

    /**
     * Schlüssel, unter dem die Antwort eines Mitglieds gespeichert wird: Damit zählt jeder nur einmal und kann seine
     * Antwort ändern. Bei anonymen Umfragen steht statt der Mitglieds-ID nur ein Hash in der Datenbank.
     */
    @NotNull
    public String participantKey(@NotNull String memberId) {
        if (!anonymous) return memberId;
        if (salt == null) throw new IllegalStateException("anonymous survey " + id + " is closed");
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(HexFormat.of().parseHex(salt), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(memberId.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    @NotNull
    public static String newSalt() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }
}
