package xyz.jupp.discord.events;

import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.events.guild.member.GuildMemberRoleAddEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import org.jetbrains.annotations.NotNull;
import xyz.jupp.discord.core.KlotzscherPub;
import xyz.jupp.discord.core.KlotzscherPubGuild;
import xyz.jupp.discord.database.RegularCollection;
import xyz.jupp.discord.log.LoggerUtil;

public class RoleChangeListener extends ListenerAdapter {

    // logger
    private final static LoggerUtil log = new LoggerUtil(RoleChangeListener.class.getSimpleName());

    private static final long REGULAR_ROLE_ID = 628302155782029332L;


    /** Die Stammkunde-Rolle gibt es nur über die aktive Zeit, nicht von Hand. */
    @Override
    public void onGuildMemberRoleAdd(@NotNull GuildMemberRoleAddEvent event) {
        if (event.getGuild().getIdLong() != KlotzscherPubGuild.GUILD_ID) return;
        boolean regularRoleAdded = event.getRoles().stream().anyMatch(role -> role.getIdLong() == REGULAR_ROLE_ID);
        if (!regularRoleAdded) return;

        Member member = event.getMember();
        if (RegularCollection.getActiveTime(member.getId()) >= KlotzscherPub.getNeededTimeForRegularRole()) return;

        Role regularRole = event.getGuild().getRoleById(REGULAR_ROLE_ID);
        if (regularRole == null) return;
        log.log("remove regular role ", member.getId());
        event.getGuild().removeRoleFromMember(member, regularRole).queue();
    }

}
