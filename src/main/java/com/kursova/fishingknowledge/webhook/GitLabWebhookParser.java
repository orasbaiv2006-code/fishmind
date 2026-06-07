package com.kursova.fishingknowledge.webhook;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Component
public class GitLabWebhookParser {

    private static final Set<String> ALLOWED_EVENTS = Set.of("push", "tag_push", "merge_request");

    public ParsedWebhookEvent parse(JsonNode payload) {
        String objectKind = text(payload, "object_kind");
        if (!ALLOWED_EVENTS.contains(objectKind)) {
            throw new UnsupportedWebhookException("Непідтримуваний тип webhook-події: " + objectKind);
        }

        if ("merge_request".equals(objectKind)) {
            return parseMergeRequest(payload);
        }

        return parsePushLikeEvent(payload, objectKind);
    }

    private ParsedWebhookEvent parsePushLikeEvent(JsonNode payload, String objectKind) {
        String projectId = firstNonBlank(text(payload, "project_id"), text(payload.path("project"), "id"));
        String ref = text(payload, "ref");
        String beforeSha = normalizeSha(text(payload, "before"));
        String afterSha = normalizeSha(text(payload, "after"));

        validateRequired(projectId, ref, afterSha);

        return new ParsedWebhookEvent(
                objectKind,
                projectId,
                ref,
                beforeSha,
                afterSha,
                collectChangedPaths(payload.path("commits"))
        );
    }

    private ParsedWebhookEvent parseMergeRequest(JsonNode payload) {
        JsonNode attributes = payload.path("object_attributes");
        String state = text(attributes, "state");
        if (!"merged".equalsIgnoreCase(state)) {
            throw new WebhookIgnoredException("Merge request ще не змерджено, індексація не потрібна.");
        }

        String projectId = firstNonBlank(
                text(attributes, "target_project_id"),
                text(payload.path("project"), "id")
        );
        String ref = firstNonBlank(text(attributes, "target_branch"), text(attributes, "source_branch"));
        String afterSha = normalizeSha(text(attributes.path("last_commit"), "id"));
        String beforeSha = normalizeSha(firstParentSha(attributes.path("last_commit").path("parent_ids")));

        validateRequired(projectId, ref, afterSha);

        return new ParsedWebhookEvent(
                "merge_request",
                projectId,
                ref,
                beforeSha,
                afterSha,
                List.of()
        );
    }

    private List<String> collectChangedPaths(JsonNode commits) {
        Set<String> paths = new LinkedHashSet<>();
        if (commits.isArray()) {
            for (JsonNode commit : commits) {
                collectArray(paths, commit.path("added"));
                collectArray(paths, commit.path("modified"));
                collectArray(paths, commit.path("removed"));
            }
        }
        return List.copyOf(paths);
    }

    private void collectArray(Set<String> paths, JsonNode values) {
        if (!values.isArray()) {
            return;
        }
        for (JsonNode value : values) {
            if (value.isTextual() && !value.asText().isBlank()) {
                paths.add(value.asText());
            }
        }
    }

    private void validateRequired(String projectId, String ref, String afterSha) {
        if (projectId == null || ref == null || afterSha == null) {
            throw new UnsupportedWebhookException("Webhook не містить обов'язкові поля project_id/ref/after_sha.");
        }
    }

    private String firstParentSha(JsonNode parentIds) {
        if (parentIds.isArray() && !parentIds.isEmpty()) {
            return parentIds.get(0).asText();
        }
        return null;
    }

    private String normalizeSha(String value) {
        if (value == null || value.isBlank() || value.matches("0{40}")) {
            return null;
        }
        return value;
    }

    private String text(JsonNode node, String fieldName) {
        JsonNode value = node.path(fieldName);
        if (value.isMissingNode() || value.isNull()) {
            return null;
        }
        String text = value.asText();
        return text == null || text.isBlank() ? null : text;
    }

    private String firstNonBlank(String first, String second) {
        return first != null && !first.isBlank() ? first : second;
    }
}
