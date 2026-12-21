package xyz.jupp.discord.events;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.GuildVoiceState;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.middleman.AudioChannel;
import net.dv8tion.jda.api.events.guild.GuildUnavailableEvent;
import net.dv8tion.jda.api.events.guild.voice.GuildVoiceUpdateEvent;
import net.dv8tion.jda.api.events.session.SessionDisconnectEvent;
import net.dv8tion.jda.api.events.session.SessionRecreateEvent;
import net.dv8tion.jda.api.events.session.SessionResumeEvent;
import net.dv8tion.jda.api.exceptions.PermissionException;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import xyz.jupp.discord.core.KlotzscherPub;
import xyz.jupp.discord.core.KlotzscherPubGuild;
import xyz.jupp.discord.database.RegularCollection;
import xyz.jupp.discord.log.LoggerUtil;
import xyz.jupp.discord.utils.PrivacyProtectionUtil;

import java.awt.*;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Erfasst die aktive Zeit in Sprachkanälen. Eine Sitzung läuft, solange jemand in einem Sprachkanal
 * außer dem AFK-Kanal ist. Beim Ende wird die Zeit in der Datenbank aufaddiert; ab 300 Stunden gibt es
 * die Stammkunde-Rolle.
 */
public class RegularRoleListener extends ListenerAdapter {

    // logger
    private final static LoggerUtil log = new LoggerUtil(RegularRoleListener.class.getSimpleName());

    private static final long REGULAR_ROLE_ID = 628302155782029332L;

    /** laufende Sitzung: Startzeitpunkt und zuletzt bekannter Name (für das Speichern beim Herunterfahren) */
    private record Session(long startMillis, String memberName) {}

    /** Zeit, die wegen eines Datenbankfehlers noch nicht gespeichert ist */
    private record Unsaved(long millis, String memberName) {}

    // member id -> laufende Sitzung
    private final static Map<String, Session> sessions = new ConcurrentHashMap<>();
    // member id -> noch nicht gespeicherte Zeit, wird beim nächsten Speichern mitgeschrieben
    private final static Map<String, Unsaved> unsaved = new ConcurrentHashMap<>();
    // Beginn einer Verbindungslücke (0 = keine): Wer in der Lücke gegangen ist, bekommt nur die Zeit bis dahin
    private static volatile long gapStartMillis = 0;


    @Override
    public void onGuildVoiceUpdate(@NotNull GuildVoiceUpdateEvent event) {
        if (event.getGuild().getIdLong() != KlotzscherPubGuild.GUILD_ID) return;
        Member member = event.getMember();
        if (!isTracked(member)) return;

        boolean wasCounting = isCountingChannel(event.getChannelLeft());
        boolean nowCounting = isCountingChannel(event.getChannelJoined());

        if (!wasCounting && nowCounting) {
            startSession(member);
        } else if (wasCounting && !nowCounting) {
            // Kanal verlassen oder in den AFK-Kanal gewechselt
            endSession(member, event.getGuild(), System.currentTimeMillis());
        }
        // Wechsel zwischen zwei normalen Kanälen: Sitzung läuft weiter
    }

    @Override
    public void onSessionDisconnect(@NotNull SessionDisconnectEvent event) {
        if (gapStartMillis == 0) gapStartMillis = event.getTimeDisconnected().toInstant().toEpochMilli();
    }

    @Override
    public void onGuildUnavailable(@NotNull GuildUnavailableEvent event) {
        if (event.getGuild().getIdLong() == KlotzscherPubGuild.GUILD_ID && gapStartMillis == 0) {
            gapStartMillis = System.currentTimeMillis();
        }
    }

    /** Wiederaufnahme: Discord spielt die verpassten Events nach, es gibt keine Lücke. */
    @Override
    public void onSessionResume(@NotNull SessionResumeEvent event) {
        gapStartMillis = 0;
    }

    /** Nach einem Neuaufbau der Session können Join/Leave-Events fehlen: Stand mit Discord abgleichen. */
    @Override
    public void onSessionRecreate(@NotNull SessionRecreateEvent event) {
        Guild guild = KlotzscherPubGuild.getGuild();
        if (guild != null) {
            reconcile(guild);
        }
    }

    /**
     * Gleicht die laufenden Sitzungen mit den aktuellen Sprachkanälen ab: startet fehlende Sitzungen und
     * beendet Sitzungen von Mitgliedern, die nicht mehr in einem zählenden Kanal sind.
     */
    public static void reconcile(@NotNull Guild guild) {
        log.log("load all active members..");
        // wer nicht mehr im Kanal ist, ist irgendwann in der Lücke gegangen: Ende = Beginn der Lücke
        long gapStart = gapStartMillis;
        long endMillis = gapStart > 0 ? gapStart : System.currentTimeMillis();
        Set<String> counting = new HashSet<>();
        for (GuildVoiceState voiceState : guild.getVoiceStates()) {
            Member member = voiceState.getMember();
            if (!isTracked(member) || !isCountingChannel(voiceState.getChannel())) continue;
            counting.add(member.getId());
            if (sessions.containsKey(member.getId())) continue;
            log.log(String.format("load member: %s (%s)", member.getEffectiveName(), member.getId()));
            startSession(member);
        }
        for (String memberId : Set.copyOf(sessions.keySet())) {
            if (counting.contains(memberId)) continue;
            try {
                Member member = guild.getMemberById(memberId);
                if (member != null) {
                    endSession(member, guild, endMillis);
                } else {
                    Session session = sessions.remove(memberId);
                    if (session != null) {
                        saveTime(memberId, session.memberName(), endMillis - session.startMillis());
                    }
                }
            } catch (RuntimeException e) {
                log.error("could not end session of " + memberId, e);
            }
        }
        gapStartMillis = 0;
        log.log("all members were loaded ");
    }

    /**
     * Schreibt die bisher gelaufene Zeit aller Sitzungen (und früher nicht gespeicherte Zeit) in die Datenbank;
     * die Sitzungen laufen ab jetzt weiter. Für /savetime und das Herunterfahren.
     * @return Anzahl erfolgreich gespeicherter Mitglieder
     */
    public static int saveAllSessions() {
        int saved = 0;
        long now = System.currentTimeMillis();
        for (Map.Entry<String, Session> entry : sessions.entrySet()) {
            Session session = entry.getValue();
            // nur ersetzen, wenn die Sitzung inzwischen nicht beendet oder neu gestartet wurde
            if (sessions.replace(entry.getKey(), session, new Session(now, session.memberName()))) {
                if (saveTime(entry.getKey(), session.memberName(), now - session.startMillis()) >= 0) saved++;
            }
        }
        // nicht gespeicherte Zeit von Mitgliedern ohne laufende Sitzung nachholen
        for (Map.Entry<String, Unsaved> entry : Map.copyOf(unsaved).entrySet()) {
            if (sessions.containsKey(entry.getKey())) continue;
            if (saveTime(entry.getKey(), entry.getValue().memberName(), 0) >= 0) saved++;
        }
        return saved;
    }

    /** @return die noch nicht gespeicherten Millisekunden (laufende Sitzung plus gemerkte Zeit) */
    public static long getRunningMillis(@NotNull String memberId) {
        Session session = sessions.get(memberId);
        Unsaved pending = unsaved.get(memberId);
        long running = session == null ? 0 : Math.max(0, System.currentTimeMillis() - session.startMillis());
        return running + (pending == null ? 0 : pending.millis());
    }


    private static void startSession(@NotNull Member member) {
        sessions.putIfAbsent(member.getId(), new Session(System.currentTimeMillis(), member.getEffectiveName()));
    }

    private static void endSession(@NotNull Member member, @NotNull Guild guild, long endMillis) {
        Session session = sessions.remove(member.getId());
        if (session == null) return;
        long total = saveTime(member.getId(), member.getEffectiveName(), endMillis - session.startMillis());

        // check if the user has the regular role time reached
        if (total >= KlotzscherPub.getNeededTimeForRegularRole() && updateRole(member, guild)) {
            TextChannel mainChannel = KlotzscherPubGuild.getMainTextChannel();
            if (mainChannel != null) {
                EmbedBuilder embedBuilder = new EmbedBuilder();
                embedBuilder.setTitle("KlotzscherPub Bot");
                embedBuilder.setColor(Color.YELLOW);
                embedBuilder.setDescription(member.getAsMention() + " ist nun ein Stammkunde. Glückwunsch!");
                mainChannel.sendMessageEmbeds(embedBuilder.build()).queue();
            }
        }
    }

    /**
     * Addiert Zeit plus früher nicht gespeicherte Zeit in der Datenbank auf. Wirft nicht: Scheitert das Schreiben
     * (z. B. MongoDB nicht erreichbar), wird die Zeit gemerkt und beim nächsten Mal mitgeschrieben.
     * @return die neue Gesamtzeit, oder -1, wenn nichts gespeichert wurde
     */
    private static long saveTime(@NotNull String memberId, @NotNull String memberName, long deltaMillis) {
        Unsaved pending = unsaved.remove(memberId);
        long millis = Math.max(0, deltaMillis) + (pending == null ? 0 : pending.millis());
        if (millis <= 0) return -1;
        try {
            return RegularCollection.addActiveTime(memberId, memberName, millis);
        } catch (RuntimeException | LinkageError e) {
            unsaved.merge(memberId, new Unsaved(millis, memberName),
                    (old, add) -> new Unsaved(old.millis() + add.millis(), add.memberName()));
            log.error("could not save " + millis + " ms of " + memberId + ", will retry: " + e, null);
            return -1;
        }
    }

    /* Updates the group to the regular customer */
    private static boolean updateRole(@NotNull Member member, @NotNull Guild guild) {
        Role regularRole = guild.getRoleById(REGULAR_ROLE_ID);
        if (regularRole == null || member.getRoles().contains(regularRole)) {
            return false;
        }
        try {
            guild.addRoleToMember(member, regularRole).queue();
        } catch (PermissionException e) {
            log.error("no permission to give " + member.getId() + " the regular role: " + e.getMessage(), null);
            return false;
        }
        log.log("updated role to Stammkunde. ", member.getId());
        return true;
    }

    private static boolean isTracked(@NotNull Member member) {
        // keine Bots, keine Systemnutzer (Aktivitäten), keine Nutzer, die aus Datenschutzgründen nicht erfasst werden
        return !member.getUser().isBot() && !member.getUser().isSystem()
                && !PrivacyProtectionUtil.isMemberProtected(member.getId());
    }

    private static boolean isCountingChannel(@Nullable AudioChannel channel) {
        return channel != null && !KlotzscherPubGuild.isAfkChannel(channel);
    }

}
