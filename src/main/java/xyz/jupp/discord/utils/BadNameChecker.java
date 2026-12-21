package xyz.jupp.discord.utils;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.exceptions.PermissionException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import xyz.jupp.discord.log.LoggerUtil;

import java.awt.*;
import java.util.Optional;

public class BadNameChecker {

    // logger
    private final static LoggerUtil logger = new LoggerUtil(BadNameChecker.class.getSimpleName());

    /**
     * Setzt einen unerwünschten Nickname auf den vorherigen zurück.
     * Wichtig: Beim Nickname-Event liefert {@code member.getEffectiveName()} bereits den NEUEN Namen,
     * deshalb muss der alte Nickname aus dem Event übergeben werden.
     */
    public static void checkNicknameChange(@NotNull Member member, @NotNull String newNickname, @Nullable String oldNickname) {
        Optional<String> badWord = NameFilter.findBadWord(newNickname);
        if (badWord.isEmpty()) return;

        String fallback = NameFilter.fallbackNickname(oldNickname, member.getUser().getEffectiveName());
        try {
            member.getGuild().modifyNickname(member, fallback).reason("Unangemessener Nickname").queue(
                    ok -> {
                        logger.log("reset nickname [" + newNickname + " -> " + fallback + "]", member.getId());
                        sendPrivateMessage(member, "❗️ Dein Nickname wurde wegen '" + badWord.get() + "' zurückgesetzt.");
                    },
                    error -> logger.error("could not reset nickname of " + member.getId() + ": " + error.getMessage(), null));
        } catch (PermissionException e) {
            logger.error("no permission to reset nickname of " + member.getId() + ": " + e.getMessage(), null);
        }
    }

    /**
     * Für Mitglieder ohne Nickname, deren angezeigter Account-Name sich geändert hat (oder deren Nickname entfernt
     * wurde): Ist der Account-Name unerwünscht, bekommen sie den neutralen Nickname.
     */
    public static void checkAccountName(@NotNull Member member) {
        if (member.getNickname() != null) return; // ein Nickname verdeckt den Account-Namen
        String accountName = member.getUser().getEffectiveName();
        Optional<String> badWord = NameFilter.findBadWord(accountName);
        if (badWord.isEmpty()) return;
        try {
            member.getGuild().modifyNickname(member, NameFilter.NEUTRAL_NICKNAME).reason("Unangemessener Name").queue(
                    ok -> {
                        logger.log("set neutral nickname for account name [" + accountName + "]", member.getId());
                        sendPrivateMessage(member, "❗️ Dein Name wird wegen '" + badWord.get() + "' auf dem Pub als '"
                                + NameFilter.NEUTRAL_NICKNAME + "' angezeigt.");
                    },
                    error -> logger.error("could not set nickname of " + member.getId() + ": " + error.getMessage(), null));
        } catch (PermissionException e) {
            logger.error("no permission to set nickname of " + member.getId() + ": " + e.getMessage(), null);
        }
    }

    /** Kickt neue Mitglieder, deren Name ein unerwünschtes Wort enthält. Erst kommt die DM, dann der Kick. */
    public static void checkOnJoin(@NotNull Member member) {
        String name = member.getEffectiveName();
        if (NameFilter.findBadWord(name).isEmpty()) return;

        MessageEmbed embed = buildEmbed("❗️Um den Pub betreten zu können, benötigst du einen angemessenen Namen!");
        try {
            member.getUser().openPrivateChannel()
                    .flatMap(channel -> channel.sendMessageEmbeds(embed))
                    .mapToResult() // auch ohne zustellbare DM weiter zum Kick
                    .flatMap(result -> member.kick().reason("Unangemessener Name"))
                    .queue(
                            ok -> logger.log("kicked because of name [" + name + "]", member.getId()),
                            error -> logger.error("could not kick " + member.getId() + ": " + error.getMessage(), null));
        } catch (PermissionException e) {
            logger.error("no permission to kick " + member.getId() + ": " + e.getMessage(), null);
        }
    }

    /** @return true, wenn der Name beim Beitritt zum Kick führt */
    public static boolean isBadName(@NotNull Member member) {
        return NameFilter.findBadWord(member.getEffectiveName()).isPresent();
    }

    private static void sendPrivateMessage(@NotNull Member member, @NotNull String content) {
        member.getUser().openPrivateChannel()
                .flatMap(channel -> channel.sendMessageEmbeds(buildEmbed(content)))
                .queue(null, error -> { /* DMs geschlossen: egal */ });
    }

    private static MessageEmbed buildEmbed(@NotNull String content) {
        EmbedBuilder embedBuilder = new EmbedBuilder();
        embedBuilder.setTitle("KlotzscherPub Bot");
        embedBuilder.setColor(Color.RED);
        embedBuilder.setDescription(content);
        return embedBuilder.build();
    }

}
