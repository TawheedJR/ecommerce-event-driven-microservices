package com.team14.amazon.user.security;

public final class JwtConfigurationManager {

    private static final JwtConfigurationManager INSTANCE = new JwtConfigurationManager();

    private final String secret;
    private final long expirationMs;
    private final String algorithm;

    private JwtConfigurationManager() {
        // Read environment variables with fallback defaults
        this.secret = requireEnv("JWT_SECRET");
        this.expirationMs = Long.parseLong(getEnvOrDefault("JWT_EXPIRATION_MS", "86400000")); // 24 hours
        this.algorithm = getEnvOrDefault("JWT_ALGORITHM", "HS256");
    }

    public static JwtConfigurationManager getInstance() {
        return INSTANCE;
    }

    public String getSecret() {
        return secret;
    }

    public long getExpirationMs() {
        return expirationMs;
    }

    public String getAlgorithm() {
        return algorithm;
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
