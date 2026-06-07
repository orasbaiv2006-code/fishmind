package com.kursova.fishingknowledge.repository;

import com.kursova.fishingknowledge.domain.IndexerJob;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface IndexerJobRepository extends JpaRepository<IndexerJob, Long> {

    long countByStatus(String status);

    @Modifying
    @Query(value = """
            INSERT INTO indexer_jobs (project_id, ref, before_sha, after_sha, changed_paths)
            VALUES (:projectId, :ref, :beforeSha, :afterSha, CAST(:changedPaths AS jsonb))
            ON CONFLICT (project_id, after_sha) DO NOTHING
            """, nativeQuery = true)
    int enqueue(
            @Param("projectId") String projectId,
            @Param("ref") String ref,
            @Param("beforeSha") String beforeSha,
            @Param("afterSha") String afterSha,
            @Param("changedPaths") String changedPaths
    );

    @Query(value = """
            SELECT *
            FROM indexer_jobs
            WHERE status = 'pending'
            ORDER BY id
            LIMIT 1
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    Optional<IndexerJob> findNextPendingForUpdate();

    @Modifying
    @Query(value = """
            UPDATE indexer_jobs
            SET status = 'processing', started_at = now()
            WHERE id = :id
            """, nativeQuery = true)
    int markProcessing(@Param("id") Long id);

    @Modifying
    @Query(value = """
            UPDATE indexer_jobs
            SET status = 'done', completed_at = now(), error_message = NULL
            WHERE id = :id
            """, nativeQuery = true)
    int markDone(@Param("id") Long id);

    @Modifying
    @Query(value = """
            UPDATE indexer_jobs
            SET status = CASE WHEN attempts + 1 >= 3 THEN 'dead' ELSE 'error' END,
                attempts = attempts + 1,
                completed_at = now(),
                error_message = :errorMessage
            WHERE id = :id
            """, nativeQuery = true)
    int markFailed(@Param("id") Long id, @Param("errorMessage") String errorMessage);
}
