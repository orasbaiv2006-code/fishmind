package com.kursova.fishingknowledge.webhook;

import com.fasterxml.jackson.databind.JsonNode;
import com.kursova.fishingknowledge.config.AppProperties;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class WebhookController {

    private final AppProperties appProperties;
    private final GitLabWebhookParser webhookParser;
    private final IndexerJobQueueService queueService;

    public WebhookController(
            AppProperties appProperties,
            GitLabWebhookParser webhookParser,
            IndexerJobQueueService queueService
    ) {
        this.appProperties = appProperties;
        this.webhookParser = webhookParser;
        this.queueService = queueService;
    }

    @PostMapping("/webhook/gitlab")
    public ResponseEntity<WebhookAcceptedResponse> receiveGitLabWebhook(
            @RequestHeader(value = "X-Gitlab-Token", required = false) String token,
            @NotNull @RequestBody JsonNode payload
    ) {
        validateToken(token);

        try {
            ParsedWebhookEvent event = webhookParser.parse(payload);
            boolean queued = queueService.enqueue(event);
            String message = queued
                    ? "Подію прийнято та додано до черги індексатора."
                    : "Подію вже було оброблено раніше, повторний запис не створено.";

            return ResponseEntity.accepted().body(new WebhookAcceptedResponse("accepted", queued, message));
        } catch (WebhookIgnoredException exception) {
            return ResponseEntity.accepted().body(new WebhookAcceptedResponse("ignored", false, exception.getMessage()));
        } catch (UnsupportedWebhookException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }

    private void validateToken(String token) {
        String expected = appProperties.webhook().gitlabSecret();
        if (expected == null || expected.isBlank() || !expected.equals(token)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Невірний X-Gitlab-Token.");
        }
    }
}
