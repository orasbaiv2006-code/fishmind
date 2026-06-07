package com.kursova.fishingknowledge.repository;

import com.kursova.fishingknowledge.domain.FishingReport;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface FishingReportRepository extends JpaRepository<FishingReport, UUID> {

    @EntityGraph(attributePaths = {"user", "spot"})
    List<FishingReport> findTop10ByOrderByCreatedAtDesc();
}
