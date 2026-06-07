package com.kursova.fishingknowledge.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

@Embeddable
public class NoteLinkId implements Serializable {

    @Column(name = "src_doc_id", nullable = false)
    private String srcDocId;

    @Column(name = "dst_doc_id", nullable = false)
    private String dstDocId;

    @Column(name = "src_chunk_id", nullable = false)
    private UUID srcChunkId;

    public NoteLinkId() {
    }

    public NoteLinkId(String srcDocId, String dstDocId, UUID srcChunkId) {
        this.srcDocId = srcDocId;
        this.dstDocId = dstDocId;
        this.srcChunkId = srcChunkId;
    }

    public String getSrcDocId() {
        return srcDocId;
    }

    public void setSrcDocId(String srcDocId) {
        this.srcDocId = srcDocId;
    }

    public String getDstDocId() {
        return dstDocId;
    }

    public void setDstDocId(String dstDocId) {
        this.dstDocId = dstDocId;
    }

    public UUID getSrcChunkId() {
        return srcChunkId;
    }

    public void setSrcChunkId(UUID srcChunkId) {
        this.srcChunkId = srcChunkId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof NoteLinkId that)) {
            return false;
        }
        return Objects.equals(srcDocId, that.srcDocId)
                && Objects.equals(dstDocId, that.dstDocId)
                && Objects.equals(srcChunkId, that.srcChunkId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(srcDocId, dstDocId, srcChunkId);
    }
}
