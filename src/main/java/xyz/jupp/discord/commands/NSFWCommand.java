package xyz.jupp.discord.commands;

import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import xyz.jupp.discord.commands.handler.Command;
import xyz.jupp.discord.commands.handler.CommandOptions;
import xyz.jupp.discord.log.LoggerUtil;
import xyz.jupp.discord.utils.EmbedMessageUtil;

import java.awt.*;

public class NSFWCommand implements Command {

    @Override
    public void action(SlashCommandInteractionEvent event) {
        Member member = event.getMember();
        Role nsfwRole = event.getGuild().getRoleById(925430805944221726L);
        if (nsfwRole == null) {
            event.replyEmbeds(EmbedMessageUtil.buildSlashCommand("Die NSFW-Rolle gibt es gerade nicht.", Color.ORANGE)).setEphemeral(true).queue();
            return;
        }
        String response = "";
        if (!member.getRoles().contains(nsfwRole)){
            event.getGuild().addRoleToMember(member, nsfwRole).queue();
            new LoggerUtil(NSFWCommand.class.getSimpleName()).log("add nsfw role", member.getId());
           response = "Du hast nun Zugriff auf den NSFW Kanal. Viel Spaß ;)";
        }else {
            response = "Du hast bereits Zugriff auf den NSFW Kanal.";
        }
        event.replyEmbeds(EmbedMessageUtil.buildSlashCommand(response, Color.BLUE)).setEphemeral(true).queue();
    }

    @Override
    public CommandOptions getCommandOptions() {
        return new CommandOptions("gibsmir", "Gibt dir die NSFW Rolle.");
    }
}
