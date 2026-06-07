package com.kursova.fishingknowledge.webhook;

import java.util.List;

public record ParsedWebhookEvent(
        String objectKind,
        String projectId,
        String ref,
        String beforeSha,
        String afterSha,
        List<String> changedPaths
) {
}
