package xyz.jupp.discord.events;

import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.guild.member.GuildMemberJoinEvent;
import net.dv8tion.jda.api.events.guild.member.update.GuildMemberUpdateNicknameEvent;
import net.dv8tion.jda.api.events.user.update.UserUpdateGlobalNameEvent;
import net.dv8tion.jda.api.events.user.update.UserUpdateNameEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import org.jetbrains.annotations.NotNull;
import xyz.jupp.discord.core.KlotzscherPubGuild;
import xyz.jupp.discord.utils.BadNameChecker;

public class NicknameListener extends ListenerAdapter {

    @Override
    public void onGuildMemberUpdateNickname(@NotNull GuildMemberUpdateNicknameEvent event) {
        if (event.getGuild().getIdLong() != KlotzscherPubGuild.GUILD_ID) return;
        Member member = event.getMember();
        if (member.getUser().isBot()) return;
        String newName = event.getNewNickname();
        if (newName == null) {
            // Nickname entfernt: jetzt ist der Account-Name zu sehen
            BadNameChecker.checkAccountName(member);
            return;
        }
        BadNameChecker.checkNicknameChange(member, newName, event.getOldNickname());
    }

    @Override
    public void onGuildMemberJoin(@NotNull GuildMemberJoinEvent event) {
        if (event.getGuild().getIdLong() != KlotzscherPubGuild.GUILD_ID) return;
        if (event.getMember().getUser().isBot()) return;
        BadNameChecker.checkOnJoin(event.getMember());
    }

    /** Anzeigename des Accounts geändert */
    @Override
    public void onUserUpdateGlobalName(@NotNull UserUpdateGlobalNameEvent event) {
        checkAccountNameOnPub(event.getUser());
    }

    /** Benutzername geändert (wird angezeigt, wenn kein Anzeigename gesetzt ist) */
    @Override
    public void onUserUpdateName(@NotNull UserUpdateNameEvent event) {
        checkAccountNameOnPub(event.getUser());
    }

    private static void checkAccountNameOnPub(@NotNull User user) {
        if (user.isBot()) return;
        Guild guild = KlotzscherPubGuild.getGuild();
        Member member = guild == null ? null : guild.getMember(user);
        if (member != null) {
            BadNameChecker.checkAccountName(member);
        }
    }

}
