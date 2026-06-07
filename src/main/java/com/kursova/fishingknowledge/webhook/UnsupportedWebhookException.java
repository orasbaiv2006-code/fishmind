package com.kursova.fishingknowledge.webhook;

public class UnsupportedWebhookException extends RuntimeException {

    public UnsupportedWebhookException(String message) {
        super(message);
    }
}
