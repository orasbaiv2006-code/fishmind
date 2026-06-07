package com.kursova.fishingknowledge.web;

import com.kursova.fishingknowledge.domain.Chunk;
import com.kursova.fishingknowledge.indexing.EmbeddingService;
import com.kursova.fishingknowledge.indexing.PgVectorFormatter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Array;
import java.sql.PreparedStatement;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class ManualNoteService {

    private static final String REPO_ID = "manual-notes";
    private static final String REPO_NAME = "Нотатки користувачів";
    private static final String COMMIT_SHA = "0000000000000000000000000000000000000002";
    private static final Pattern TITLE_PATTERN = Pattern.compile("(?m)^#\\s+(.+)$");
    private static final Pattern IMAGE_PATTERN = Pattern.compile("!\\[(?!Фото])[^]]+]\\(((?:https?://|/uploads/)[^\\s)]+)\\)");
    private static final Pattern UPLOADED_PHOTO_PATTERN = Pattern.compile("!\\[Фото]\\((/uploads/[^\\s)]+)\\)");
    private static final Pattern VIDEO_PATTERN = Pattern.compile("\\[Відео:[^]]+]\\((https?://[^\\s)]+)\\)");
    private static final Pattern DESCRIPTION_PATTERN = Pattern.compile("(?s)## Опис\\s*(.*?)(?:\\n## |\\z)");
    private static final Pattern COORDINATES_PATTERN = Pattern.compile("Координати:\\s*\\[?(-?\\d+(?:\\.\\d+)?),\\s*(-?\\d+(?:\\.\\d+)?)");
    private static final Pattern FISH_SPECIES_PATTERN = Pattern.compile("(?s)## Види риб\\s*(.*?)(?:\\n## |\\z)");

    private static final String INSERT_CHUNK_SQL = """
            INSERT INTO chunks (
                repo_id, repo_name, file_path, language, chunk_type,
                start_line, end_line, content, commit_sha, embedding_model,
                embedding, source_kind, doc_id, doc_type, domain, subdomain,
                content_language, difficulty, embedding_priority, tags
            )
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS vector(768)), 'doc', ?, ?, ?, ?, ?, ?, ?, ?)
            RETURNING doc_id
            """;

    private static final String UPDATE_CHUNK_SQL = """
            UPDATE chunks
            SET language = ?,
                chunk_type = ?,
                end_line = ?,
                content = ?,
                embedding_model = ?,
                embedding = CAST(? AS vector(768)),
                doc_type = ?,
                domain = ?,
                subdomain = ?,
                content_language = ?,
                difficulty = ?,
                embedding_priority = ?,
                tags = ?,
                indexed_at = now()
            WHERE id = ?
            RETURNING doc_id
            """;

    private final JdbcTemplate jdbcTemplate;
    private final EmbeddingService embeddingService;

    public ManualNoteService(JdbcTemplate jdbcTemplate, EmbeddingService embeddingService) {
        this.jdbcTemplate = jdbcTemplate;
        this.embeddingService = embeddingService;
    }

    @Transactional
    public String save(AddNoteForm form) {
        String title = form.isKnotGuide()
                ? requireText(form.getKnotName(), "Назва вузла")
                : requireText(form.getTitle(), "Заголовок");
        String type = normalizeType(form.getType());
        String body = structuredBody(form);
        String content = form.isKnotGuide() || form.isSpot() ? body : markdown(title, type, body);
        content = prependUploadedImage(form, content);
        String embedding = PgVectorFormatter.format(embeddingService.embedText(content));
        UUID existingId = parseId(form.getId());

        if (existingId != null) {
            return updateChunk(existingId, form, type, content, embedding);
        }

        String docId = "manual-%s-%s".formatted(type, UUID.randomUUID());
        String filePath = "manual/%s.md".formatted(docId);
        return insertChunk(form, type, content, embedding, docId, filePath);
    }

    @Transactional(readOnly = true)
    public AddNoteForm toForm(Chunk chunk) {
        AddNoteForm form = new AddNoteForm();
        form.setId(chunk.getId().toString());

        if ("knot".equals(chunk.getSubdomain())) {
            form.setType("knot-guide");
            form.setKnotName(firstMatch(TITLE_PATTERN, chunk.getContent(), chunk.getDocId()));
            form.setKnotImageUrl(firstMatch(IMAGE_PATTERN, chunk.getContent(), ""));
            form.setUploadedImageUrl(firstMatch(UPLOADED_PHOTO_PATTERN, chunk.getContent(), ""));
            form.setKnotVideoUrl(firstMatch(VIDEO_PATTERN, chunk.getContent(), ""));
            form.setKnotDescription(firstMatch(DESCRIPTION_PATTERN, chunk.getContent(), stripMarkdownTitle(chunk.getContent())));
            return form;
        }

        if ("spot".equals(chunk.getSubdomain())) {
            form.setType("spot");
            form.setTitle(firstMatch(TITLE_PATTERN, chunk.getContent(), chunk.getDocId()));
            Matcher coordinates = COORDINATES_PATTERN.matcher(chunk.getContent());
            if (coordinates.find()) {
                form.setLatitude(coordinates.group(1));
                form.setLongitude(coordinates.group(2));
            }
            form.setFishSpecies(firstMatch(FISH_SPECIES_PATTERN, chunk.getContent(), ""));
            form.setUploadedImageUrl(firstMatch(UPLOADED_PHOTO_PATTERN, chunk.getContent(), ""));
            form.setContent(firstMatch(DESCRIPTION_PATTERN, chunk.getContent(), stripMarkdownTitle(chunk.getContent())));
            return form;
        }

        form.setType(switch (chunk.getSubdomain() == null ? "" : chunk.getSubdomain()) {
            case "spot" -> "spot";
            case "report" -> "report";
            default -> chunk.getDocType();
        });
        form.setTitle(firstMatch(TITLE_PATTERN, chunk.getContent(), chunk.getDocId()));
        form.setUploadedImageUrl(firstMatch(UPLOADED_PHOTO_PATTERN, chunk.getContent(), ""));
        form.setContent(stripMarkdownTitle(chunk.getContent()));
        return form;
    }

    private String insertChunk(AddNoteForm form, String type, String content, String embedding, String docId, String filePath) {
        return jdbcTemplate.query(connection -> {
            PreparedStatement statement = connection.prepareStatement(INSERT_CHUNK_SQL);
            statement.setString(1, REPO_ID);
            statement.setString(2, REPO_NAME);
            statement.setString(3, filePath);
            statement.setString(4, "markdown");
            statement.setString(5, "doc");
            statement.setInt(6, 1);
            statement.setInt(7, content.split("\\R", -1).length);
            statement.setString(8, content);
            statement.setString(9, COMMIT_SHA);
            statement.setString(10, embeddingService.model());
            statement.setString(11, embedding);
            statement.setString(12, docId);
            statement.setString(13, type);
            statement.setString(14, "fishing");
            statement.setString(15, subdomain(form));
            statement.setString(16, "uk");
            statement.setString(17, "beginner");
            statement.setString(18, form.isKnotGuide() ? "critical" : "normal");
            Array tags = connection.createArrayOf("text", tags(type, form));
            statement.setArray(19, tags);
            return statement;
        }, resultSet -> {
            if (resultSet.next()) {
                return resultSet.getString("doc_id");
            }
            throw new IllegalStateException("PostgreSQL не повернув doc_id для нової нотатки.");
        });
    }

    private String updateChunk(UUID id, AddNoteForm form, String type, String content, String embedding) {
        return jdbcTemplate.query(connection -> {
            PreparedStatement statement = connection.prepareStatement(UPDATE_CHUNK_SQL);
            statement.setString(1, "markdown");
            statement.setString(2, "doc");
            statement.setInt(3, content.split("\\R", -1).length);
            statement.setString(4, content);
            statement.setString(5, embeddingService.model());
            statement.setString(6, embedding);
            statement.setString(7, type);
            statement.setString(8, "fishing");
            statement.setString(9, subdomain(form));
            statement.setString(10, "uk");
            statement.setString(11, "beginner");
            statement.setString(12, form.isKnotGuide() ? "critical" : "normal");
            Array tags = connection.createArrayOf("text", tags(type, form));
            statement.setArray(13, tags);
            statement.setObject(14, id);
            return statement;
        }, resultSet -> {
            if (resultSet.next()) {
                return resultSet.getString("doc_id");
            }
            throw new IllegalStateException("Chunk для редагування не знайдено.");
        });
    }

    private String markdown(String title, String type, String body) {
        return """
                # %s

                ## Тип нотатки
                %s

                ## Нотатка рибалки
                %s
                """.formatted(title, typeLabel(type), body);
    }

    private String normalizeType(String type) {
        if (type == null || type.isBlank()) {
            return "guide";
        }
        String normalized = Normalizer.normalize(type, Normalizer.Form.NFKC)
                .trim()
                .toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "spot", "водойма" -> "spot";
            case "report", "звіт" -> "report";
            case "knot-guide", "довідник (вузол)", "вузол" -> "guide";
            default -> "guide";
        };
    }

    private String typeLabel(String type) {
        return switch (type) {
            case "spot" -> "Водойма";
            case "report" -> "Звіт";
            default -> "Довідник";
        };
    }

    private String[] tags(String type, AddNoteForm form) {
        List<String> tags = form.isKnotGuide()
                ? List.of("ручна-нотатка", "вузол", "довідник")
                : switch (type) {
                    case "spot" -> List.of("ручна-нотатка", "водойма", "мапа");
                    case "report" -> List.of("ручна-нотатка", "звіт", "улов");
                    default -> List.of("ручна-нотатка", "довідник", "рибалка");
                };
        return tags.toArray(String[]::new);
    }

    private String knotMarkdownBody(AddNoteForm form) {
        String knotName = requireText(form.getKnotName(), "Назва вузла");
        String videoUrl = form.getKnotVideoUrl() == null || form.getKnotVideoUrl().isBlank()
                ? "https://www.youtube.com/results?search_query=%D1%80%D0%B8%D0%B1%D0%B0%D0%BB%D1%8C%D1%81%D1%8C%D0%BA%D0%B8%D0%B9+%D0%B2%D1%83%D0%B7%D0%BE%D0%BB"
                : form.getKnotVideoUrl().trim();
        String imageMarkdown = form.getKnotImageUrl() == null || form.getKnotImageUrl().isBlank()
                ? ""
                : "![Схема вузла](%s)%n%n".formatted(form.getKnotImageUrl().trim());
        String description = requireText(form.getKnotDescription(), "Опис вузла");

        return """
                %s# %s

                ## Опис
                %s

                ## Корисні відеоматеріали
                - [Відео: Туторіал як в'язати вузол](%s)
                """.formatted(imageMarkdown, knotName, description, videoUrl);
    }

    private String spotMarkdownBody(AddNoteForm form, String title) {
        String latitude = requireText(form.getLatitude(), "Широта");
        String longitude = requireText(form.getLongitude(), "Довгота");
        String fishSpecies = form.getFishSpecies() == null || form.getFishSpecies().isBlank()
                ? "-"
                : form.getFishSpecies().trim();
        String description = requireText(form.getContent(), "Опис водойми");

        return """
                # %s

                ## Опис
                %s

                ## Географія
                Координати: [%s, %s](https://www.google.com/maps/search/?api=1&query=%s,%s).

                ## Види риб
                %s
                """.formatted(title, description, latitude, longitude, latitude, longitude, fishSpecies);
    }

    private String structuredBody(AddNoteForm form) {
        if (form.isKnotGuide()) {
            return knotMarkdownBody(form);
        }
        if (form.isSpot()) {
            return spotMarkdownBody(form, requireText(form.getTitle(), "Заголовок"));
        }
        return requireText(form.getContent(), "Текст ноти");
    }

    private String prependUploadedImage(AddNoteForm form, String content) {
        if (form.getUploadedImageUrl() == null || form.getUploadedImageUrl().isBlank()) {
            return content;
        }
        String imageMarkdown = "![Фото](%s)%n%n".formatted(form.getUploadedImageUrl().trim());
        if (content.startsWith(imageMarkdown)) {
            return content;
        }
        return imageMarkdown + content;
    }

    private String subdomain(AddNoteForm form) {
        if (form.isKnotGuide()) {
            return "knot";
        }
        if (form.isSpot()) {
            return "spot";
        }
        if ("report".equals(normalizeType(form.getType()))) {
            return "report";
        }
        return "manual";
    }

    private UUID parseId(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        return UUID.fromString(id);
    }

    private String firstMatch(Pattern pattern, String content, String fallback) {
        Matcher matcher = pattern.matcher(content == null ? "" : content);
        return matcher.find() ? matcher.group(1).trim() : fallback;
    }

    private String stripMarkdownTitle(String content) {
        if (content == null || content.isBlank()) {
            return "";
        }
        return stripLeadingUploadedPhotos(content)
                .replaceFirst("(?s)^#\\s+.*?\\R+", "")
                .trim();
    }

    private String stripLeadingUploadedPhotos(String content) {
        return content.replaceFirst("(?s)^(?:!\\[Фото]\\(/uploads/[^\\s)]+\\)\\R*)+", "").trim();
    }

    private String requireText(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("%s не може бути порожнім.".formatted(fieldName));
        }
        return value.trim();
    }
}
