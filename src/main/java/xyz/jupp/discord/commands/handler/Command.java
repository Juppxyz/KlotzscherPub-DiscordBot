package xyz.jupp.discord.commands.handler;

import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import org.jetbrains.annotations.NotNull;

public interface Command {

    void action(SlashCommandInteractionEvent event);
    CommandOptions getCommandOptions();

    /** Optionen, Unterbefehle und Rechte für die Anmeldung bei Discord */
    default void configure(@NotNull SlashCommandData data) {}

}
