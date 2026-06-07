package com.kursova.fishingknowledge.search;

import com.kursova.fishingknowledge.indexing.EmbeddingService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

@Service
public class HybridSearchService {

    private static final int DEFAULT_LIMIT = 20;
    private static final Set<String> STOP_WORDS = Set.of(
            "де", "куди", "як", "що", "коли", "чому", "який", "яка", "яке", "які",
            "ловити", "ловлю", "ловля", "ловиться", "зловити", "спіймати", "шукати",
            "риба", "рибу", "риби", "рибалка", "рибалки", "рибалити", "місце", "місця",
            "на", "у", "в", "і", "й", "та", "чи", "або", "для", "про", "з", "зі", "до",
            "краще", "можна", "потрібно", "треба", "саме"
    );

    private static final String SEARCH_SQL = """
            WITH scored AS (
                SELECT
                    id,
                    repo_name,
                    file_path,
                    start_line,
                    end_line,
                    content,
                    source_kind,
                    doc_id,
                    doc_type,
                    domain,
                    subdomain,
                    embedding_priority,
                    GREATEST(0.0, 1.0 - (embedding <=> __QUERY_VECTOR__::vector(768))) AS vector_norm,
                    GREATEST(
                        LEAST(ts_rank(content_tsv, plainto_tsquery('simple', ?)) / 20.0, 1.0),
                        CASE WHEN LOWER(content) ILIKE ? THEN 0.5 ELSE 0.0 END,
                        CASE
                            WHEN CAST(? AS text) IS NOT NULL
                             AND regexp_replace(LOWER(content), '[ь''’`]', '', 'g') ~ CAST(? AS text)
                            THEN 0.55
                            ELSE 0.0
                        END
                    ) AS fulltext_norm,
                    CASE
                        WHEN (
                            LOWER(COALESCE(subdomain, '')) = 'knot'
                            OR LOWER(COALESCE(doc_type, '')) IN ('guide', 'knot', 'knot-guide')
                        ) AND ? THEN
                            CASE embedding_priority
                                WHEN 'critical' THEN 2.0
                                WHEN 'high' THEN 1.2
                                WHEN 'low' THEN 0.8
                                ELSE 1.0
                            END
                        WHEN (
                            LOWER(COALESCE(subdomain, '')) = 'knot'
                            OR LOWER(COALESCE(doc_type, '')) IN ('guide', 'knot', 'knot-guide')
                        ) THEN 0.45
                        WHEN (
                            LOWER(COALESCE(subdomain, '')) IN ('spot', 'spots', 'location')
                            OR LOWER(COALESCE(doc_type, '')) IN ('spot', 'spots', 'location')
                            OR LOWER(COALESCE(domain, '')) IN ('spot', 'spots', 'location')
                        ) AND ? THEN 1.35
                        WHEN (
                            LOWER(COALESCE(subdomain, '')) IN ('report', 'reports')
                            OR LOWER(COALESCE(doc_type, '')) IN ('report', 'reports')
                            OR LOWER(COALESCE(domain, '')) IN ('report', 'reports')
                        ) AND ? THEN 1.15
                        ELSE
                            CASE embedding_priority
                                WHEN 'critical' THEN 1.3
                                WHEN 'high' THEN 1.2
                                WHEN 'low' THEN 0.8
                                ELSE 1.0
                            END
                    END AS priority_multiplier
                FROM chunks
                WHERE embedding_model = ?
            ),
            calculated AS (
                SELECT
                    *,
                    (0.7 * vector_norm + 0.3 * fulltext_norm) AS base_score
                FROM scored
            )
            SELECT
                *,
                (base_score * priority_multiplier) AS combined_score
            FROM calculated
            ORDER BY combined_score DESC
            LIMIT ?
            """;

    private final EmbeddingService embeddingService;
    private final JdbcTemplate jdbcTemplate;

    public HybridSearchService(EmbeddingService embeddingService, JdbcTemplate jdbcTemplate) {
        this.embeddingService = embeddingService;
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<HybridSearchResult> search(String query) {
        return search(query, DEFAULT_LIMIT);
    }

    public List<HybridSearchResult> search(String query, int limit) {
        if (query == null || query.isBlank()) {
            return List.of();
        }

        String queryEmbedding = embeddingService.embedTextAsPgVector(query);
        String searchSql = SEARCH_SQL.replace("__QUERY_VECTOR__", quoteVectorLiteral(queryEmbedding));
        String exactPattern = containsPattern(query);
        List<String> stems = meaningfulStems(query);
        String stemRegex = stemRegex(stems);
        boolean knotIntent = isKnotIntent(stems, query);
        boolean locationIntent = isLocationIntent(stems, query, knotIntent);
        boolean reportIntent = isReportIntent(stems, query, knotIntent);
        int safeLimit = Math.max(1, Math.min(limit, 100));

        return jdbcTemplate.query(
                searchSql,
                (resultSet, rowNum) -> new HybridSearchResult(
                        resultSet.getObject("id", java.util.UUID.class),
                        resultSet.getString("repo_name"),
                        resultSet.getString("file_path"),
                        resultSet.getInt("start_line"),
                        resultSet.getInt("end_line"),
                        resultSet.getString("content"),
                        resultSet.getString("source_kind"),
                        resultSet.getString("doc_id"),
                        resultSet.getString("doc_type"),
                        resultSet.getString("domain"),
                        resultSet.getString("subdomain"),
                        resultSet.getString("embedding_priority"),
                        resultSet.getDouble("vector_norm"),
                        resultSet.getDouble("fulltext_norm"),
                        resultSet.getDouble("base_score"),
                        resultSet.getDouble("priority_multiplier"),
                        resultSet.getDouble("combined_score")
                ),
                query,
                exactPattern,
                stemRegex,
                stemRegex,
                knotIntent,
                locationIntent,
                reportIntent,
                embeddingService.model(),
                safeLimit
        );
    }

    private String quoteVectorLiteral(String vector) {
        return "'" + vector + "'";
    }

    private String containsPattern(String query) {
        return "%" + query.toLowerCase(Locale.ROOT).trim() + "%";
    }

    private List<String> meaningfulStems(String query) {
        LinkedHashSet<String> stems = new LinkedHashSet<>();
        String[] tokens = query.toLowerCase(Locale.ROOT).split("\\P{L}+");
        for (String token : tokens) {
            if (token.isBlank() || STOP_WORDS.contains(token)) {
                continue;
            }
            String stem = ukrainianStem(token);
            if (stem.length() >= 3 && !STOP_WORDS.contains(stem)) {
                stems.add(stem);
            }
            if (stems.size() >= 8) {
                break;
            }
        }
        return List.copyOf(stems);
    }

    private String stemRegex(List<String> stems) {
        if (stems.isEmpty()) {
            return null;
        }
        return stems.stream()
                .map(this::postgresRegexLiteral)
                .reduce((left, right) -> left + "|" + right)
                .orElse(null);
    }

    private String postgresRegexLiteral(String value) {
        return value.replaceAll("([\\\\.\\[\\]{}()*+?^$|])", "\\\\$1");
    }

    private boolean isKnotIntent(List<String> stems, String query) {
        String normalized = normalizeForSearch(query);
        return stems.stream().anyMatch(stem -> stem.startsWith("вузл")
                || stem.startsWith("гач")
                || stem.startsWith("ліск")
                || stem.startsWith("шнур")
                || stem.startsWith("пал")
                || stem.startsWith("морквин")
                || stem.startsWith("кривав"))
                || normalized.contains("привяз")
                || normalized.contains("завяз")
                || normalized.contains("в'яз")
                || normalized.contains("вяз");
    }

    private boolean isLocationIntent(List<String> stems, String query, boolean knotIntent) {
        if (knotIntent) {
            return false;
        }
        String normalized = normalizeForSearch(query);
        return normalized.contains("де")
                || normalized.contains("водойм")
                || normalized.contains("місц")
                || normalized.contains("точк")
                || normalized.contains("берег")
                || normalized.contains("озер")
                || normalized.contains("річ")
                || normalized.contains("водосхов")
                || stems.stream().anyMatch(this::looksLikeFishStem);
    }

    private boolean isReportIntent(List<String> stems, String query, boolean knotIntent) {
        if (knotIntent) {
            return false;
        }
        String normalized = normalizeForSearch(query);
        return normalized.contains("звіт")
                || normalized.contains("улов")
                || normalized.contains("погода")
                || normalized.contains("нажив")
                || normalized.contains("снаст")
                || normalized.contains("клюв")
                || stems.stream().anyMatch(this::looksLikeFishStem);
    }

    private boolean looksLikeFishStem(String stem) {
        return stem.startsWith("окун")
                || stem.startsWith("карас")
                || stem.startsWith("короп")
                || stem.startsWith("лящ")
                || stem.startsWith("щук")
                || stem.startsWith("судак")
                || stem.startsWith("сом")
                || stem.startsWith("плотв")
                || stem.startsWith("лин")
                || stem.startsWith("амур")
                || stem.startsWith("товстолоб")
                || stem.startsWith("краснопір")
                || stem.startsWith("сазан");
    }

    private String normalizeForSearch(String value) {
        return value == null
                ? ""
                : value.toLowerCase(Locale.ROOT)
                        .replace("ь", "")
                        .replace("'", "")
                        .replace("’", "")
                        .replace("`", "");
    }

    private String ukrainianStem(String token) {
        if (token == null || token.isBlank()) {
            return "";
        }

        String cleaned = Pattern.compile("[^\\p{L}]").matcher(token).replaceAll("");
        if (cleaned.contains("вузл") || "вузол".equals(cleaned)) {
            return "вузл";
        }
        if (cleaned.startsWith("окун")) {
            return "окун";
        }
        if (cleaned.startsWith("карас") || cleaned.startsWith("карась")) {
            return "карас";
        }
        if (cleaned.startsWith("щук")) {
            return "щук";
        }

        String[] endings = {
                "ями", "ами", "ого", "ому", "ими", "ої", "ій", "ий", "ою", "ею", "ем", "ом",
                "ах", "ях", "ів", "ев", "ов", "ки", "и", "а", "я", "у", "ю", "і", "ї", "е", "о", "ь"
        };

        for (String ending : endings) {
            if (cleaned.length() - ending.length() >= 3 && cleaned.endsWith(ending)) {
                return cleaned.substring(0, cleaned.length() - ending.length());
            }
        }
        return normalizeForSearch(cleaned);
    }
}
