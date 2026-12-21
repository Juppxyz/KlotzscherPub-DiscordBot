package xyz.jupp.discord.commands;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.DefaultMemberPermissions;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import org.jetbrains.annotations.NotNull;
import xyz.jupp.discord.commands.handler.Command;
import xyz.jupp.discord.commands.handler.CommandOptions;
import xyz.jupp.discord.events.RegularRoleListener;
import xyz.jupp.discord.utils.EmbedMessageUtil;

import java.awt.*;

public class SaveCurrentTimesCommand implements Command {

    private static final long OWNER_ID = 213669319358283777L;

    @Override
    public void action(SlashCommandInteractionEvent event) {
        if (event.getUser().getIdLong() != OWNER_ID) {
            event.replyEmbeds(EmbedMessageUtil.buildSlashCommand("Das darfst du leider nicht.", Color.ORANGE))
                    .setEphemeral(true).queue();
            return;
        }
        // Datenbankzugriffe können dauern: erst bestätigen, dann speichern
        event.deferReply(true).queue();
        int saved = RegularRoleListener.saveAllSessions();
        event.getHook().sendMessageEmbeds(
                EmbedMessageUtil.buildSlashCommand("Fertig: " + saved + " laufende Sitzung(en) gespeichert.", Color.BLUE)
        ).queue();
    }

    @Override
    public void configure(@NotNull SlashCommandData data) {
        data.setDefaultPermissions(DefaultMemberPermissions.enabledFor(Permission.ADMINISTRATOR));
    }

    @Override
    public CommandOptions getCommandOptions() {
        return new CommandOptions("savetime", "Speichert die Zeit aller aktiven Spieler.");
    }
}
