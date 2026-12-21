package xyz.jupp.discord.log;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import xyz.jupp.discord.database.LogStore;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public class LoggerUtil {

    // Datenbank-Logs schreibt ein eigener Thread. Ist die Datenbank weg, fallen die ältesten weg, statt sich zu stapeln
    private static final ExecutorService databaseWriter = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(1000), runnable -> {
        Thread thread = new Thread(runnable, "log-writer");
        thread.setDaemon(true);
        return thread;
    }, new ThreadPoolExecutor.DiscardOldestPolicy());

    private final Logger logger;


    public LoggerUtil(@NotNull String className) {
        this.logger = LoggerFactory.getLogger(className);
    }


    // writes the log in the console
    public void log(@NotNull String content){
        logger.info(content);
    }


    public void warn(@NotNull String content){
        logger.warn(content);
    }


    public void error(@NotNull String content, @Nullable Exception exception){
        if (exception != null){
            exception.printStackTrace();
        }
        logger.warn("EXCEPTION " + content);
    }


    // writes the log in the database
    public void log(@NotNull String content, @NotNull String info){
        writeToDatabase("INFO", content, info);
    }


    public void warn(@NotNull String content, @NotNull String info){
        writeToDatabase("WARN", content, info);
    }


    private void writeToDatabase(String type, String content, String info){
        databaseWriter.execute(() -> {
            try {
                if (LogStore.isAvailable()) {
                    LogStore.insert(type, content, info);
                    return;
                }
            } catch (RuntimeException e) {
                logger.warn("could not write log to database: " + e.getMessage());
            }
            logger.info(content + " (" + info + ")");
        });
    }


}
