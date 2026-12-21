package xyz.jupp.discord.commands;

import net.dv8tion.jda.api.entities.emoji.Emoji;
import net.dv8tion.jda.api.entities.messages.MessagePoll;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import net.dv8tion.jda.api.utils.messages.MessagePollBuilder;
import net.dv8tion.jda.api.utils.messages.MessagePollData;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import xyz.jupp.discord.commands.handler.Command;
import xyz.jupp.discord.commands.handler.CommandOptions;
import xyz.jupp.discord.log.LoggerUtil;
import xyz.jupp.discord.survey.SurveyDraft;
import xyz.jupp.discord.survey.SurveyListener;
import xyz.jupp.discord.survey.SurveyParser;
import xyz.jupp.discord.survey.SurveyService;
import xyz.jupp.discord.utils.EmbedMessageUtil;

import java.awt.*;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * <ul>
 *     <li>/umfrage abstimmung: schnelle Frage als eingebaute Discord-Umfrage</li>
 *     <li>/umfrage fragebogen: Formular mit freien Antworten und Auswahl (siehe {@link SurveyListener})</li>
 *     <li>/umfrage liste: laufende und zuletzt beendete Fragebögen</li>
 * </ul>
 */
public class SurveyCommand implements Command {

    private final static LoggerUtil logger = new LoggerUtil(SurveyCommand.class.getSimpleName());

    private static final int DEFAULT_HOURS = 24;

    @Override
    public void configure(@NotNull SlashCommandData data) {
        OptionData template = new OptionData(OptionType.STRING, "vorlage", "Womit das Formular vorausgefüllt ist");
        for (SurveyDraft.Template value : SurveyDraft.Template.values()) template.addChoice(value.title, value.name());

        data.addSubcommands(
                new SubcommandData("abstimmung", "Schnelle Frage zum Anklicken")
                        .addOptions(new OptionData(OptionType.STRING, "frage", "Worüber wird abgestimmt?", true)
                                .setMaxLength(MessagePoll.MAX_QUESTION_TEXT_LENGTH))
                        .addOption(OptionType.STRING, "antworten", "Mit | getrennt, z. B. Freitag | Samstag. Leer = Ja / Nein")
                        .addOption(OptionType.BOOLEAN, "mehrfach", "Darf man mehrere Antworten wählen?")
                        .addOptions(new OptionData(OptionType.INTEGER, "dauer", "Wie lange läuft sie? Standard: 1 Tag")
                                .addChoice("1 Stunde", 1).addChoice("6 Stunden", 6).addChoice("1 Tag", 24)
                                .addChoice("3 Tage", 72).addChoice("1 Woche", 168)),
                new SubcommandData("fragebogen", "Mehrere Fragen mit freien Antworten, auf Wunsch anonym").addOptions(template),
                new SubcommandData("liste", "Zeigt laufende und zuletzt beendete Fragebögen"));
    }

    @Override
    public void action(SlashCommandInteractionEvent event) {
        String subcommand = String.valueOf(event.getSubcommandName());
        if (subcommand.equals("liste")) {
            SurveyListener.showList(event);
            return;
        }
        if (!SurveyService.mayCreate(event.getMember())) {
            reply(event, "Du kannst derzeit leider noch keine Umfragen starten.", Color.RED);
            return;
        }
        switch (subcommand) {
            case "abstimmung" -> startPoll(event);
            case "fragebogen" -> SurveyListener.startDraft(event, SurveyDraft.Template.valueOf(
                    event.getOption("vorlage", SurveyDraft.Template.FEEDBACK.name(), OptionMapping::getAsString)));
            default -> reply(event, "Diesen Befehl kenne ich nicht.", Color.ORANGE);
        }
    }

    private static void startPoll(SlashCommandInteractionEvent event) {
        MessagePollData poll;
        try {
            poll = buildPoll(event.getOption("frage", "", OptionMapping::getAsString),
                    event.getOption("antworten", OptionMapping::getAsString),
                    event.getOption("mehrfach", false, OptionMapping::getAsBoolean),
                    event.getOption("dauer", DEFAULT_HOURS, OptionMapping::getAsInt));
        } catch (SurveyParser.FormatException e) {
            reply(event, e.getMessage(), Color.ORANGE);
            return;
        }
        logger.log("create new poll", event.getUser().getId());
        event.replyPoll(poll).queue(null, error -> logger.error("could not create poll: " + error.getMessage(), null));
    }

    static MessagePollData buildPoll(@NotNull String question, @Nullable String answers, boolean multiple, int hours)
            throws SurveyParser.FormatException {
        if (question.isBlank()) throw new SurveyParser.FormatException("Es fehlt noch die Frage.");
        MessagePollBuilder poll = MessagePollData.builder(question.strip())
                .setMultiAnswer(multiple)
                .setDuration(hours, TimeUnit.HOURS);
        if (answers == null || answers.isBlank()) {
            return poll.addAnswer("Ja", Emoji.fromUnicode("✅")).addAnswer("Nein", Emoji.fromUnicode("❌")).build();
        }
        List<String> parsed = SurveyParser.parsePollAnswers(answers);
        for (String answer : parsed) poll.addAnswer(answer);
        return poll.build();
    }

    private static void reply(SlashCommandInteractionEvent event, String text, Color color) {
        event.replyEmbeds(EmbedMessageUtil.buildSlashCommand(text, color)).setEphemeral(true).queue();
    }

    @Override
    public CommandOptions getCommandOptions() {
        return new CommandOptions("umfrage", "Abstimmungen und Fragebögen");
    }
}
