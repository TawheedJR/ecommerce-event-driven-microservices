package com.team14.amazon.gateway.security;

public final class JwtConfigurationManager {

    private static final JwtConfigurationManager INSTANCE = new JwtConfigurationManager();

    private final String secret;

    private JwtConfigurationManager() {
        this.secret = requireEnv("JWT_SECRET");
    }

    public static JwtConfigurationManager getInstance() {
        return INSTANCE;
    }

    public String getSecret() {
        return secret;
    }

    private String getEnvOrDefault(String key, String defaultValue) {
        String value = System.getenv(key);
        return (value != null && !value.isBlank()) ? value : defaultValue;
    }

    // No fallback on purpose: a default signing key in the source would let anyone forge tokens.
    private static String requireEnv(String key) {
        String value = System.getenv(key);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(key + " is not set. Copy .env.example to .env and set it.");
        }
        return value;
    }
}
