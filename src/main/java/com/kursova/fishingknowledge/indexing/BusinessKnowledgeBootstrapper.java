package com.kursova.fishingknowledge.indexing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Array;
import java.sql.PreparedStatement;
import java.util.List;
import java.util.UUID;

@Component
@Order(1)
public class BusinessKnowledgeBootstrapper implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(BusinessKnowledgeBootstrapper.class);

    private static final String REPO_ID = "fishing-site";
    private static final String REPO_NAME = "Розумна база знань для рибалок";
    private static final String LOCAL_COMMIT_SHA = "0000000000000000000000000000000000000001";

    private static final String INSERT_CHUNK_SQL = """
            INSERT INTO chunks (
                repo_id, repo_name, file_path, language, chunk_type,
                start_line, end_line, content, commit_sha, embedding_model,
                embedding, source_kind, doc_id, doc_type, domain, subdomain,
                content_language, difficulty, embedding_priority, tags
            )
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS vector(768)), 'doc', ?, ?, ?, ?, ?, ?, ?, ?)
            RETURNING id
            """;

    private final JdbcTemplate jdbcTemplate;
    private final EmbeddingService embeddingService;

    public BusinessKnowledgeBootstrapper(JdbcTemplate jdbcTemplate, EmbeddingService embeddingService) {
        this.jdbcTemplate = jdbcTemplate;
        this.embeddingService = embeddingService;
    }

    @Override
    @Transactional
    public void run(String... args) {
        List<BusinessKnowledgeItem> items = loadFishingSpots();
        items.addAll(loadFishingReports());
        items.addAll(fishingKnotGuides());

        if (items.isEmpty()) {
            log.info("Стартове індексування пропущено: бізнес-записів для chunks немає.");
            return;
        }

        jdbcTemplate.update("DELETE FROM chunks WHERE repo_id = ? AND file_path LIKE 'business/%'", REPO_ID);

        int indexed = 0;
        for (BusinessKnowledgeItem item : items) {
            UUID chunkId = insertChunk(item);
            if ("report".equals(item.kind())) {
                jdbcTemplate.update(
                        "UPDATE fishing_reports SET is_indexed = true, indexed_chunk_id = ? WHERE id = ?",
                        chunkId,
                        item.sourceId()
                );
            }
            indexed++;
        }

        log.info("Стартове індексування бізнес-даних завершено: {} chunks готові для гібридного пошуку.", indexed);
    }

    private List<BusinessKnowledgeItem> loadFishingSpots() {
        return jdbcTemplate.query("""
                SELECT
                    id,
                    name,
                    region,
                    latitude,
                    longitude,
                    description,
                    array_to_string(fish_species, ', ') AS species
                FROM fishing_spots
                ORDER BY name
                """, (resultSet, rowNum) -> {
            UUID id = resultSet.getObject("id", UUID.class);
            String title = resultSet.getString("name");
            String latitude = resultSet.getString("latitude");
            String longitude = resultSet.getString("longitude");
            String content = """
                    # %s

                    ## Опис водойми
                    %s

                    ## Географія
                    Регіон: %s.
                    Координати: [%s, %s](https://www.google.com/maps/search/?api=1&query=%s,%s).

                    ## Види риб
                    %s

                    ## Корисні відеоматеріали
                    %s
                    """.formatted(
                    title,
                    resultSet.getString("description"),
                    resultSet.getString("region"),
                    latitude,
                    longitude,
                    latitude,
                    longitude,
                    emptyAsDash(resultSet.getString("species")),
                    videoLinksForSpot(title)
            );

            return new BusinessKnowledgeItem(
                    id,
                    "spot",
                    "business/spots/%s.md".formatted(id),
                    "spot-%s".formatted(id),
                    title,
                    content,
                    "normal",
                    new String[]{"водойма", "мапа", "рибалка"}
            );
        });
    }

    private List<BusinessKnowledgeItem> loadFishingReports() {
        return jdbcTemplate.query("""
                SELECT
                    r.id,
                    r.title,
                    r.content,
                    r.catch_date,
                    r.weather,
                    r.rating,
                    array_to_string(r.fish_species, ', ') AS species,
                    s.name AS spot_name,
                    u.display_name AS author_name
                FROM fishing_reports r
                LEFT JOIN fishing_spots s ON s.id = r.spot_id
                LEFT JOIN users u ON u.id = r.user_id
                ORDER BY r.created_at DESC
                """, (resultSet, rowNum) -> {
            UUID id = resultSet.getObject("id", UUID.class);
            String title = resultSet.getString("title");
            String content = """
                    # %s

                    ## Польова нотатка
                    %s

                    ## Умови
                    Водойма: %s.
                    Автор: %s.
                    Дата улову: %s.
                    Погода: %s.
                    Оцінка: %s.

                    ## Види риб
                    %s
                    """.formatted(
                    title,
                    resultSet.getString("content"),
                    emptyAsDash(resultSet.getString("spot_name")),
                    emptyAsDash(resultSet.getString("author_name")),
                    emptyAsDash(resultSet.getString("catch_date")),
                    emptyAsDash(resultSet.getString("weather")),
                    emptyAsDash(resultSet.getString("rating")),
                    emptyAsDash(resultSet.getString("species"))
            );

            return new BusinessKnowledgeItem(
                    id,
                    "report",
                    "business/reports/%s.md".formatted(id),
                    "report-%s".formatted(id),
                    title,
                    content,
                    "normal",
                    new String[]{"звіт", "улов", "нотатка"}
            );
        });
    }

    private UUID insertChunk(BusinessKnowledgeItem item) {
        String embedding = PgVectorFormatter.format(embeddingService.embedText(item.content()));

        return jdbcTemplate.query(connection -> {
            PreparedStatement statement = connection.prepareStatement(INSERT_CHUNK_SQL);
            statement.setString(1, REPO_ID);
            statement.setString(2, REPO_NAME);
            statement.setString(3, item.filePath());
            statement.setString(4, "markdown");
            statement.setString(5, "doc");
            statement.setInt(6, 1);
            statement.setInt(7, item.content().split("\\R", -1).length);
            statement.setString(8, item.content());
            statement.setString(9, LOCAL_COMMIT_SHA);
            statement.setString(10, embeddingService.model());
            statement.setString(11, embedding);
            statement.setString(12, item.docId());
            statement.setString(13, "project");
            statement.setString(14, "fishing");
            statement.setString(15, item.kind());
            statement.setString(16, "uk");
            statement.setString(17, "beginner");
            statement.setString(18, item.embeddingPriority());
            Array tags = connection.createArrayOf("text", item.tags());
            statement.setArray(19, tags);
            return statement;
        }, resultSet -> {
            if (resultSet.next()) {
                return resultSet.getObject("id", UUID.class);
            }
            throw new IllegalStateException("PostgreSQL не повернув id для стартового business chunk.");
        });
    }

    private String emptyAsDash(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }

    private List<BusinessKnowledgeItem> fishingKnotGuides() {
        return List.of(
                knotGuide(
                        "palomar",
                        "Вузол Паломар",
                        "https://upload.wikimedia.org/wikipedia/commons/8/8e/Barb07.Palomarknoten.jpg",
                        """
                                Вузол Паломар підходить для прив'язування малих гачків, вертлюжків і легких приманок.
                                Для поплавкової риболовлі він корисний тоді, коли треба швидко та надійно закріпити гачок на тонкій лісці.

                                Як в'язати:
                                1. Складіть кінець ліски навпіл і протягніть подвійну петлю у вушко гачка.
                                2. Зав'яжіть простий вільний вузол, не затягуючи його.
                                3. Пропустіть гачок крізь велику петлю.
                                4. Змочіть вузол і рівномірно затягніть обидва кінці ліски.

                                Коли використовувати: малі гачки на поплавок, вертлюжки, невеликі блешні та джиг-головки.
                                """,
                        "https://www.youtube.com/results?search_query=%D0%B2%D1%83%D0%B7%D0%BE%D0%BB+%D0%BF%D0%B0%D0%BB%D0%BE%D0%BC%D0%B0%D1%80"
                ),
                knotGuide(
                        "blood",
                        "Кривавий вузол",
                        "https://upload.wikimedia.org/wikipedia/commons/a/a2/BloodKnot_Final.jpg",
                        """
                                Кривавий вузол потрібен для з'єднання ліски з ліскою приблизно однакового діаметра.
                                Він компактний, добре проходить крізь кільця вудилища і підходить для поводків.

                                Як в'язати:
                                1. Покладіть два кінці ліски назустріч один одному з перекриттям 12-15 см.
                                2. Одним кінцем зробіть 5-7 обертів навколо другої ліски.
                                3. Проведіть кінець назад у середній проміжок між лісками.
                                4. Повторіть ті самі дії другим кінцем у протилежний бік.
                                5. Змочіть вузол і повільно стягніть обидві основні ліски.

                                Коли використовувати: подовження основної ліски, ремонт обриву, зв'язування поводків однакового діаметра.
                                """,
                        "https://www.youtube.com/results?search_query=%D0%BA%D1%80%D0%B8%D0%B2%D0%B0%D0%B2%D0%B8%D0%B9+%D0%B2%D1%83%D0%B7%D0%BE%D0%BB"
                ),
                knotGuide(
                        "carrot",
                        "Вузол Морквина",
                        "https://commons.wikimedia.org/wiki/Special:Redirect/file/Albright_knot_diagram_retouched.png",
                        """
                                Вузол Морквина використовують для з'єднання плетеного шнура з монофільною або флюорокарбоновою ліскою.
                                Його головна перевага — витягнута форма, яка краще проходить крізь кільця під час закидання.

                                Як в'язати:
                                1. Зробіть невелику петлю або слабкий вузол на товстішій лісці чи флюорокарбоні.
                                2. Протягніть шнур крізь петлю та залиште робочий кінець 15-20 см.
                                3. Обмотайте шнуром подвійну ділянку ліски 8-10 разів в один бік.
                                4. Поверніться обертами назад до петлі ще 6-8 разів.
                                5. Протягніть кінець шнура назад у петлю, змочіть і затягніть вузол поступово.

                                Коли використовувати: спінінг, фідер, поводок зі флюорокарбону, з'єднання шнура з лідером.
                                """,
                        "https://www.youtube.com/results?search_query=%D0%B2%D1%83%D0%B7%D0%BE%D0%BB+%D0%BC%D0%BE%D1%80%D0%BA%D0%B2%D0%B8%D0%BD%D0%B0"
                )
        );
    }

    private BusinessKnowledgeItem knotGuide(String slug, String title, String imageUrl, String description, String videoUrl) {
        String content = """
                # %s

                ![Схема вузла](%s)

                ## Опис
                %s

                ## Корисні відеоматеріали
                - [Відео: Туторіал як в'язати вузол](%s)
                """.formatted(title, imageUrl, description, videoUrl);

        return new BusinessKnowledgeItem(
                UUID.nameUUIDFromBytes(slug.getBytes()),
                "knot",
                "business/knots/%s.md".formatted(slug),
                "fishing-knot-%s".formatted(slug),
                title,
                content,
                "critical",
                new String[]{"вузли", "гачок", "ліска", "шнур", "довідник"}
        );
    }

    private String videoLinksForSpot(String title) {
        return switch (title) {
            case "Київське водосховище" -> """
                    - [YouTube: риболовля на Київському водосховищі](https://www.youtube.com/results?search_query=%D0%9A%D0%B8%D1%97%D0%B2%D1%81%D1%8C%D0%BA%D0%B5+%D0%B2%D0%BE%D0%B4%D0%BE%D1%81%D1%85%D0%BE%D0%B2%D0%B8%D1%89%D0%B5+%D1%80%D0%B8%D0%B1%D0%BE%D0%BB%D0%BE%D0%B2%D0%BB%D1%8F)
                    - [YouTube: судак на Київському морі](https://www.youtube.com/results?search_query=%D1%81%D1%83%D0%B4%D0%B0%D0%BA+%D0%9A%D0%B8%D1%97%D0%B2%D1%81%D1%8C%D0%BA%D0%B5+%D0%BC%D0%BE%D1%80%D0%B5+%D1%80%D0%B8%D0%B1%D0%BE%D0%BB%D0%BE%D0%B2%D0%BB%D1%8F)
                    """;
            case "Озеро Світязь" -> """
                    - [YouTube: риболовля на озері Світязь](https://www.youtube.com/results?search_query=%D0%9E%D0%B7%D0%B5%D1%80%D0%BE+%D0%A1%D0%B2%D1%96%D1%82%D1%8F%D0%B7%D1%8C+%D1%80%D0%B8%D0%B1%D0%BE%D0%BB%D0%BE%D0%B2%D0%BB%D1%8F)
                    - [YouTube: спінінг на Світязі](https://www.youtube.com/results?search_query=%D0%A1%D0%B2%D1%96%D1%82%D1%8F%D0%B7%D1%8C+%D1%81%D0%BF%D1%96%D0%BD%D1%96%D0%BD%D0%B3+%D1%80%D0%B8%D0%B1%D0%BE%D0%BB%D0%BE%D0%B2%D0%BB%D1%8F)
                    """;
            default -> "- [YouTube: відео про риболовлю на водоймі](https://www.youtube.com/results?search_query=%D1%80%D0%B8%D0%B1%D0%BE%D0%BB%D0%BE%D0%B2%D0%BB%D1%8F)";
        };
    }

    private record BusinessKnowledgeItem(
            UUID sourceId,
            String kind,
            String filePath,
            String docId,
            String title,
            String content,
            String embeddingPriority,
            String[] tags
    ) {
    }
}
