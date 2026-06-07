package com.kursova.fishingknowledge.repository;

import com.kursova.fishingknowledge.domain.Chunk;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ChunkRepository extends JpaRepository<Chunk, UUID> {

    long countBySourceKind(String sourceKind);

    long countBySubdomain(String subdomain);

    long countBySubdomainOrDocType(String subdomain, String docType);

    @Query("""
            SELECT count(c)
            FROM Chunk c
            WHERE lower(coalesce(c.subdomain, '')) IN ('spot', 'spots', 'location')
               OR lower(coalesce(c.docType, '')) IN ('spot', 'spots', 'location')
               OR lower(coalesce(c.domain, '')) IN ('spot', 'spots', 'location')
            """)
    long countFishingSpotChunks();

    Optional<Chunk> findFirstByDocIdOrderByIndexedAtDesc(String docId);

    List<Chunk> findBySubdomainOrderByDocIdAsc(String subdomain);

    List<Chunk> findBySubdomainOrDocTypeOrderByDocIdAsc(String subdomain, String docType);

    @Query("""
            SELECT c
            FROM Chunk c
            WHERE lower(coalesce(c.subdomain, '')) IN ('spot', 'spots', 'location')
               OR lower(coalesce(c.docType, '')) IN ('spot', 'spots', 'location')
               OR lower(coalesce(c.domain, '')) IN ('spot', 'spots', 'location')
            ORDER BY c.docId ASC
            """)
    List<Chunk> findFishingSpotChunks();

    Optional<Chunk> findFirstByDocId(String docId);
}
