package com.kursova.fishingknowledge.repository;

import com.kursova.fishingknowledge.domain.IndexerState;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IndexerStateRepository extends JpaRepository<IndexerState, String> {
}
