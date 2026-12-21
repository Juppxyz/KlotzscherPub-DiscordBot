package xyz.jupp.discord.commands;

import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import net.dv8tion.jda.api.utils.messages.MessagePollData;
import org.junit.jupiter.api.Test;
import xyz.jupp.discord.survey.SurveyParser;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SurveyCommandTest {

    @Test
    void commandCanBeRegistered() {
        SlashCommandData data = Commands.slash("umfrage", "x");
        new SurveyCommand().configure(data);
        assertEquals(List.of("abstimmung", "fragebogen", "liste"), data.getSubcommands().stream().map(SubcommandData::getName).toList());
        assertNotNull(data.toData());
    }

    private static int answers(MessagePollData poll) {
        return poll.toData().getArray("answers").length();
    }

    @Test
    void buildsPolls() throws SurveyParser.FormatException {
        assertEquals(2, answers(SurveyCommand.buildPoll("Pizza?", null, false, 24)));
        assertEquals(3, answers(SurveyCommand.buildPoll("Wann?", "Fr | Sa | So", true, 168)));
        assertThrows(SurveyParser.FormatException.class, () -> SurveyCommand.buildPoll("Wann?", "Fr", false, 1));
        assertThrows(SurveyParser.FormatException.class, () -> SurveyCommand.buildPoll("  ", null, false, 1));
    }
}
