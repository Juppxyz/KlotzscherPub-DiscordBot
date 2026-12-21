package xyz.jupp.discord.events;

import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.events.guild.member.GuildMemberJoinEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import org.jetbrains.annotations.NotNull;
import xyz.jupp.discord.core.KlotzscherPubGuild;
import xyz.jupp.discord.log.LoggerUtil;
import xyz.jupp.discord.utils.BadNameChecker;

public class OnGuildJoinListener extends ListenerAdapter {

    private static final long GUEST_ROLE_ID = 628504141030752256L;

    // logger
    private final static LoggerUtil logger = new LoggerUtil(OnGuildJoinListener.class.getSimpleName());

    @Override
    public void onGuildMemberJoin(@NotNull GuildMemberJoinEvent event) {
        if (event.getGuild().getIdLong() != KlotzscherPubGuild.GUILD_ID) return;
        // wird ohnehin gleich wegen des Namens gekickt (NicknameListener, Bots ausgenommen)
        if (!event.getMember().getUser().isBot() && BadNameChecker.isBadName(event.getMember())) return;

        Role guestRole = event.getGuild().getRoleById(GUEST_ROLE_ID);
        if (guestRole == null) {
            logger.error("guest role " + GUEST_ROLE_ID + " not found", null);
            return;
        }
        event.getGuild().addRoleToMember(event.getMember(), guestRole).queue(
                ok -> logger.log("update role for new member to Guest", event.getMember().getId()),
                error -> logger.error("could not add guest role to " + event.getMember().getId() + ": " + error.getMessage(), null));
    }


}
