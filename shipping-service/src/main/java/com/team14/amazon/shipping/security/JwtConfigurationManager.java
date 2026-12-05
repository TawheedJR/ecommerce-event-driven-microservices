package com.team14.amazon.shipping.security;


public final class JwtConfigurationManager {

    private static final JwtConfigurationManager INSTANCE = new JwtConfigurationManager();

    private final String secret;

    private JwtConfigurationManager() {
        this.secret = resolveSecret();
    }

    private static String resolveSecret() {
        String fromEnv = System.getenv("JWT_SECRET");
        if (fromEnv != null && !fromEnv.isBlank()) {
            return fromEnv;
        }
        throw new IllegalStateException("JWT_SECRET is not set. Copy .env.example to .env and set it.");
    }

    public static JwtConfigurationManager getInstance() {
        return INSTANCE;
    }

    public String getSecret() {
        return secret;
    }

}
