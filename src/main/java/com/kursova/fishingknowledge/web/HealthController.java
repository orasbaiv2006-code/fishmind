package com.kursova.fishingknowledge.web;

import com.kursova.fishingknowledge.repository.IndexerJobRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import java.sql.Connection;
import java.util.Map;

@RestController
public class HealthController {

    private final DataSource dataSource;
    private final IndexerJobRepository indexerJobRepository;

    public HealthController(DataSource dataSource, IndexerJobRepository indexerJobRepository) {
        this.dataSource = dataSource;
        this.indexerJobRepository = indexerJobRepository;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        String dbConnection = checkDatabase();
        return Map.of(
                "status", "ok".equals(dbConnection) ? "ok" : "degraded",
                "db_connection", dbConnection,
                "jobs_pending_count", indexerJobRepository.countByStatus("pending")
        );
    }

    private String checkDatabase() {
        try (Connection ignored = dataSource.getConnection()) {
            return "ok";
        } catch (Exception exception) {
            return exception.getMessage();
        }
    }
}
