package xyz.jupp.discord.utils;

import io.github.cdimascio.dotenv.Dotenv;


public class SecretKey {
    private static final Dotenv dotenv = Dotenv.configure()
            .ignoreIfMalformed()
            .ignoreIfMissing()
            .load();

    private static String getOptional(String key) {
        String envValue = System.getenv(key);
        if (envValue != null && !envValue.isBlank()) {
            return envValue;
        }
        String dotenvValue = dotenv.get(key);
        return (dotenvValue == null || dotenvValue.isBlank()) ? null : dotenvValue;
    }

    private static String getRequired(String key) {
        String value = getOptional(key);
        if (value == null) {
            throw new IllegalStateException("Missing required configuration value: " + key
                    + ". Set it as an environment variable or in .env.");
        }
        return value;
    }

    /** z. B. jdbc:postgresql://postgres:5432/discord */
    public final static String databaseUrl = getRequired("DATABASE_URL");
    public final static String databaseUser = getRequired("DATABASE_USER");
    public final static String databasePassword = getRequired("DATABASE_PASSWORD");

    public final static String key = getRequired("SECRET_KEY");

}
