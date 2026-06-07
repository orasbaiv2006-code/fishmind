package com.kursova.fishingknowledge.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;

@Entity
@Table(name = "indexer_state")
public class IndexerState {

    @Id
    @Column(name = "repo_id")
    private String repoId;

    @Column(name = "repo_name", nullable = false)
    private String repoName;

    @Column(name = "last_commit_sha", nullable = false, length = 40)
    private String lastCommitSha;

    @Column(name = "last_indexed_at")
    private OffsetDateTime lastIndexedAt;

    @Column(name = "chunk_count")
    private Integer chunkCount = 0;

    private String status = "ok";

    public String getRepoId() {
        return repoId;
    }

    public void setRepoId(String repoId) {
        this.repoId = repoId;
    }

    public String getRepoName() {
        return repoName;
    }

    public void setRepoName(String repoName) {
        this.repoName = repoName;
    }

    public String getLastCommitSha() {
        return lastCommitSha;
    }

    public void setLastCommitSha(String lastCommitSha) {
        this.lastCommitSha = lastCommitSha;
    }

    public OffsetDateTime getLastIndexedAt() {
        return lastIndexedAt;
    }

    public void setLastIndexedAt(OffsetDateTime lastIndexedAt) {
        this.lastIndexedAt = lastIndexedAt;
    }

    public Integer getChunkCount() {
        return chunkCount;
    }

    public void setChunkCount(Integer chunkCount) {
        this.chunkCount = chunkCount;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }
}
