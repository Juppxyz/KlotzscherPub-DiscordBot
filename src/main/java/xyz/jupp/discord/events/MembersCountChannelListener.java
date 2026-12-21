package xyz.jupp.discord.events;

import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel;
import net.dv8tion.jda.api.events.guild.member.GuildMemberJoinEvent;
import net.dv8tion.jda.api.events.guild.member.GuildMemberRemoveEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import org.jetbrains.annotations.NotNull;
import xyz.jupp.discord.core.KlotzscherPubGuild;
import xyz.jupp.discord.database.MemberCountCollection;
import xyz.jupp.discord.log.LoggerUtil;

public class MembersCountChannelListener extends ListenerAdapter {

    // channel name:
    // » Mitglieder: ZAHL

    private static final LoggerUtil logger = new LoggerUtil(MembersCountChannelListener.class.getSimpleName());

    @Override
    public void onGuildMemberJoin(@NotNull GuildMemberJoinEvent event) {
        if (event.getGuild().getIdLong() != KlotzscherPubGuild.GUILD_ID) return;
        updateMemberCountChannel();
    }

    @Override
    public void onGuildMemberRemove(@NotNull GuildMemberRemoveEvent event) {
        if (event.getGuild().getIdLong() != KlotzscherPubGuild.GUILD_ID) return;
        updateMemberCountChannel();
    }

    public static void updateMemberCountChannel() {
        Guild guild = KlotzscherPubGuild.getGuild();
        VoiceChannel channel = KlotzscherPubGuild.getMemberCountChannel();
        if (guild == null || channel == null) {
            logger.warn("member count channel " + KlotzscherPubGuild.MEMBER_COUNT_CHANNEL_ID + " not found");
            return;
        }
        int amountOfMembers = guild.getMemberCount();
        String placeholder = "» Mitglieder: " + amountOfMembers;
        logger.log("updated name for members-count channel", String.valueOf(amountOfMembers));
        new MemberCountCollection().saveGuildMemberCount(amountOfMembers);
        channel.getManager().setName(placeholder).queue();
    }

}
