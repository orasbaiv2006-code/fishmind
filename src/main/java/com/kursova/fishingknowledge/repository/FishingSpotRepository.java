package com.kursova.fishingknowledge.repository;

import com.kursova.fishingknowledge.domain.FishingSpot;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface FishingSpotRepository extends JpaRepository<FishingSpot, UUID> {

    List<FishingSpot> findByRegionIgnoreCase(String region);
}
