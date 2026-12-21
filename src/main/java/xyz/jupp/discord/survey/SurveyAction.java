package xyz.jupp.discord.survey;

import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * Was ein Knopf oder Formular der Fragebögen auslöst. Aktion und Ziel stehen in der Discord-ID der Komponente
 * ("umfrage:participate:665f…"), deshalb funktionieren die Knöpfe auch nach einem Neustart des Bots.
 */
public enum SurveyAction {
    /** Ziel: die Umfrage */
    PARTICIPATE, ANSWER_FORM, ANSWER_FIX, ANSWER_WITHDRAW,
    MANAGE, RESULTS, SHARE, END, END_CONFIRM, REUSE, DELETE, DELETE_CONFIRM,
    /** Ziel: der Entwurf */
    DRAFT_FORM, DRAFT_PUBLISH, DRAFT_EDIT, DRAFT_DISCARD;

    private static final String PREFIX = "umfrage";

    @NotNull
    public String id(@NotNull String target) {
        return PREFIX + ":" + name().toLowerCase(Locale.ROOT) + ":" + target;
    }

    public record Target(@NotNull SurveyAction action, @NotNull String id) {}

    /** @return leer, wenn die ID nicht von den Fragebögen stammt */
    public static Optional<Target> parse(@NotNull String componentId) {
        String[] parts = componentId.split(":", 3);
        if (parts.length != 3 || !parts[0].equals(PREFIX)) return Optional.empty();
        return Arrays.stream(values())
                .filter(action -> action.name().toLowerCase(Locale.ROOT).equals(parts[1]))
                .findFirst().map(action -> new Target(action, parts[2]));
    }
}
