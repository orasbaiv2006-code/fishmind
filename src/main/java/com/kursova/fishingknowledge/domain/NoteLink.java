package com.kursova.fishingknowledge.domain;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;

@Entity
@Table(name = "note_links")
public class NoteLink {

    @EmbeddedId
    private NoteLinkId id;

    @ManyToOne(fetch = FetchType.LAZY)
    @MapsId("srcChunkId")
    @JoinColumn(name = "src_chunk_id", nullable = false)
    private Chunk sourceChunk;

    @Column(name = "alias")
    private String alias;

    public NoteLinkId getId() {
        return id;
    }

    public void setId(NoteLinkId id) {
        this.id = id;
    }

    public Chunk getSourceChunk() {
        return sourceChunk;
    }

    public void setSourceChunk(Chunk sourceChunk) {
        this.sourceChunk = sourceChunk;
    }

    public String getSrcDocId() {
        return id != null ? id.getSrcDocId() : null;
    }

    public String getDstDocId() {
        return id != null ? id.getDstDocId() : null;
    }

    public String getAlias() {
        return alias;
    }

    public void setAlias(String alias) {
        this.alias = alias;
    }
}
