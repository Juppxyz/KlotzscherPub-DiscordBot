package xyz.jupp.discord.commands.handler;


import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.InteractionContextType;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import xyz.jupp.discord.commands.*;
import xyz.jupp.discord.core.KlotzscherPub;
import xyz.jupp.discord.core.KlotzscherPubGuild;

import java.util.*;

import static xyz.jupp.discord.core.KlotzscherPub.getJda;


public class CommandHandler extends ListenerAdapter {

    private static final Map<String, Command> commands = new HashMap<>();
    public synchronized static Map<String, Command> getCommands() {
        return commands;
    }

    private static final Logger log = LoggerFactory.getLogger(CommandHandler.class);

    @Override
    public void onSlashCommandInteraction(@NotNull SlashCommandInteractionEvent event) {
        // Befehle gibt es nur auf dem KlotzscherPub (nicht in DMs oder auf fremden Servern)
        if (event.getGuild() == null || event.getGuild().getIdLong() != KlotzscherPubGuild.GUILD_ID
                || event.getMember() == null) {
            return;
        }

        Command command = commands.get(event.getName());
        if (command != null) {
            log.info("execute command {} ({})", event.getName(), event.getMember().getId());
            command.action(event);
        }
    }

    public static void registerCommands() {
        log.info(KlotzscherPub.getPrefix() + "register all commands");
        List<Command> commands = Arrays.asList(
                new SaveCurrentTimesCommand(),
                new ActiveCommand(),
                new HelpCommand(),
                new NSFWCommand(),
                new TopCommand(),
                new SurveyCommand()
        );

        List<SlashCommandData> slashCommands = new ArrayList<>();
        for (Command command : commands) {
            String name = command.getCommandOptions().getCommandName();
            getCommands().put(name, command);
            SlashCommandData commandData = Commands.slash(name, command.getCommandOptions().getDescription())
                    .setContexts(InteractionContextType.GUILD);
            command.configure(commandData);
            slashCommands.add(commandData);
        }
        // ersetzt die komplette Liste: Befehle, die es hier nicht mehr gibt, verschwinden damit auch bei Discord
        getJda().updateCommands().addCommands(slashCommands).queue();
    }

}
