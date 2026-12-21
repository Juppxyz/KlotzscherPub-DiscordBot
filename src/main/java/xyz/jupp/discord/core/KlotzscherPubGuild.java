package xyz.jupp.discord.core;

import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel;
import net.dv8tion.jda.api.entities.channel.middleman.AudioChannel;
import org.jetbrains.annotations.Nullable;

import static xyz.jupp.discord.core.KlotzscherPub.getJda;

/**
 * IDs des KlotzscherPubs. Guild und Kanäle werden bei jedem Aufruf frisch aus dem JDA-Cache geholt:
 * Nach einem Neuaufbau der Discord-Session ersetzt JDA die Objekte, gespeicherte Referenzen wären dann veraltet.
 */
public final class KlotzscherPubGuild {
    private KlotzscherPubGuild() {}

    public static final long GUILD_ID = 628250514756468760L;
    // labern
    public static final long MAIN_TEXT_CHANNEL_ID = 795763625017081856L;
    public static final long MEMBER_COUNT_CHANNEL_ID = 936185824968597584L;
    // Pausenraum: Zeit hier zählt nicht als aktive Zeit. Verschoben wird von Discord selbst (Servereinstellungen).
    public static final long AFK_CHANNEL_ID = 628525193236840458L;

    /** @return der KlotzscherPub, oder null, solange er (noch) nicht im Cache ist */
    @Nullable
    public static Guild getGuild() {
        return getJda().getGuildById(GUILD_ID);
    }

    @Nullable
    public static TextChannel getMainTextChannel() {
        Guild guild = getGuild();
        return guild == null ? null : guild.getTextChannelById(MAIN_TEXT_CHANNEL_ID);
    }

    @Nullable
    public static VoiceChannel getMemberCountChannel() {
        Guild guild = getGuild();
        return guild == null ? null : guild.getVoiceChannelById(MEMBER_COUNT_CHANNEL_ID);
    }

    public static boolean isAfkChannel(@Nullable AudioChannel channel) {
        if (channel == null) return false;
        if (channel.getIdLong() == AFK_CHANNEL_ID) return true;
        VoiceChannel afk = channel.getGuild().getAfkChannel();
        return afk != null && afk.getIdLong() == channel.getIdLong();
    }
}
