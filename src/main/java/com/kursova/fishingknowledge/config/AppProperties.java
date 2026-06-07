package com.kursova.fishingknowledge.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
        Webhook webhook,
        GitLab gitlab,
        Indexer indexer
) {
    public record Webhook(String gitlabSecret) {
    }

    public record GitLab(String baseUrl, String privateToken) {
    }

    public record Indexer(boolean enabled, long pollDelayMs) {
    }
}
