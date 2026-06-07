package com.kursova.fishingknowledge.repository;

import com.kursova.fishingknowledge.domain.NoteLink;
import com.kursova.fishingknowledge.domain.NoteLinkId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NoteLinkRepository extends JpaRepository<NoteLink, NoteLinkId> {
}
