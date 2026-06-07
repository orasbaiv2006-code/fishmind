package com.kursova.fishingknowledge.webhook;

public record WebhookAcceptedResponse(
        String status,
        boolean queued,
        String message
) {
}
