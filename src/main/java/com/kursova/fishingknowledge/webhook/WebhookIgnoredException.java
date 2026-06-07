package com.kursova.fishingknowledge.webhook;

public class WebhookIgnoredException extends RuntimeException {

    public WebhookIgnoredException(String message) {
        super(message);
    }
}
