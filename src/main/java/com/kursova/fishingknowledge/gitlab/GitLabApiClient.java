package com.kursova.fishingknowledge.gitlab;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.kursova.fishingknowledge.config.AppProperties;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Component
public class GitLabApiClient {

    private final AppProperties appProperties;
    private final WebClient webClient;

    public GitLabApiClient(AppProperties appProperties, WebClient.Builder webClientBuilder) {
        this.appProperties = appProperties;
        this.webClient = webClientBuilder
                .baseUrl(appProperties.gitlab().baseUrl())
                .defaultHeader("PRIVATE-TOKEN", appProperties.gitlab().privateToken() == null ? "" : appProperties.gitlab().privateToken())
                .build();
    }

    public CompareResult compare(String projectId, String fromSha, String toSha) {
        CompareResponse response = webClient.get()
                .uri(uriBuilder -> uriBuilder
                        .pathSegment("projects", projectId, "repository", "compare")
                        .queryParam("from", fromSha)
                        .queryParam("to", toSha)
                        .build())
                .retrieve()
                .bodyToMono(CompareResponse.class)
                .block();

        Set<String> changed = new LinkedHashSet<>();
        Set<String> removed = new LinkedHashSet<>();
        if (response != null && response.diffs() != null) {
            for (DiffItem diff : response.diffs()) {
                if (diff.deletedFile()) {
                    removed.add(diff.oldPath());
                } else {
                    changed.add(diff.newPath());
                }
            }
        }
        return new CompareResult(List.copyOf(changed), List.copyOf(removed));
    }

    public String getFile(String projectId, String ref, String filePath) {
        return webClient.get()
                .uri(uriBuilder -> uriBuilder
                        .pathSegment("projects", projectId, "repository", "files", filePath, "raw")
                        .queryParam("ref", ref)
                        .build())
                .retrieve()
                .bodyToMono(String.class)
                .block();
    }

    public String getRepoHead(String projectId, String branch) {
        BranchResponse response = webClient.get()
                .uri(uriBuilder -> uriBuilder
                        .pathSegment("projects", projectId, "repository", "branches", branch)
                        .build())
                .retrieve()
                .bodyToMono(BranchResponse.class)
                .block();
        return response != null && response.commit() != null ? response.commit().id() : null;
    }

    private record CompareResponse(List<DiffItem> diffs) {
    }

    private record DiffItem(
            @JsonProperty("old_path") String oldPath,
            @JsonProperty("new_path") String newPath,
            @JsonProperty("deleted_file") boolean deletedFile
    ) {
    }

    private record BranchResponse(Commit commit) {
    }

    private record Commit(String id) {
    }
}
