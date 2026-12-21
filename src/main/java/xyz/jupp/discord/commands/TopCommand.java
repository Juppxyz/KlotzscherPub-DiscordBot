package xyz.jupp.discord.commands;

import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import xyz.jupp.discord.commands.handler.Command;
import xyz.jupp.discord.commands.handler.CommandOptions;
import xyz.jupp.discord.database.RegularCollection;
import xyz.jupp.discord.log.LoggerUtil;
import xyz.jupp.discord.utils.EmbedMessageUtil;

import java.awt.*;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

public class TopCommand implements Command {

    // logger
    private final static LoggerUtil logger = new LoggerUtil(TopCommand.class.getSimpleName());

    @Override
    public void action(SlashCommandInteractionEvent event) {
        Member member = event.getMember();
        logger.log("execute top command", member.getId());

        Optional<RegularCollection.TopEntry> top = RegularCollection.getMostActive();
        if (top.isEmpty()) {
            event.replyEmbeds(EmbedMessageUtil.buildSlashCommand("Es wurde noch keine aktive Zeit erfasst.", Color.BLUE))
                    .setEphemeral(true).queue();
            return;
        }

        long activeTime = TimeUnit.MILLISECONDS.toHours(top.get().activeTime());
        String timeText = activeTime == 1 ? "1 Stunde" : activeTime + " Stunden";
        event.replyEmbeds(EmbedMessageUtil.buildSlashCommand("🏆 King of the Hill ist: " + top.get().memberName() + ", mit stolzen " + timeText + "!", Color.BLUE)).queue();
    }

    @Override
    public CommandOptions getCommandOptions() {
        return new CommandOptions("top", "Zeigt den User mit der größten aktiven Zeit an.");
    }
}
