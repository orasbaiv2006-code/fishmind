package com.kursova.fishingknowledge.web;

import com.kursova.fishingknowledge.repository.ChunkRepository;
import com.kursova.fishingknowledge.repository.FishingReportRepository;
import com.kursova.fishingknowledge.repository.FishingSpotRepository;
import com.kursova.fishingknowledge.search.HybridSearchResult;
import com.kursova.fishingknowledge.search.HybridSearchService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@Controller
public class SearchController {

    private static final Logger log = LoggerFactory.getLogger(SearchController.class);

    private final HybridSearchService hybridSearchService;
    private final FishingSpotRepository fishingSpotRepository;
    private final FishingReportRepository fishingReportRepository;
    private final ChunkRepository chunkRepository;

    public SearchController(
            HybridSearchService hybridSearchService,
            FishingSpotRepository fishingSpotRepository,
            FishingReportRepository fishingReportRepository,
            ChunkRepository chunkRepository
    ) {
        this.hybridSearchService = hybridSearchService;
        this.fishingSpotRepository = fishingSpotRepository;
        this.fishingReportRepository = fishingReportRepository;
        this.chunkRepository = chunkRepository;
    }

    @GetMapping("/search")
    public String search(
            @RequestParam String query,
            @RequestParam(defaultValue = "20") int limit,
            Model model
    ) {
        addCounters(model);
        model.addAttribute("query", query);

        try {
            List<HybridSearchResult> results = hybridSearchService.search(query, limit);
            model.addAttribute("searchResults", results);
        } catch (RuntimeException exception) {
            log.warn("Гібридний пошук не виконано для запиту '{}'.", query, exception);
            model.addAttribute("searchError", "Пошук не виконано: " + exception.getMessage());
            model.addAttribute("searchResults", List.of());
        }

        return "home";
    }

    private void addCounters(Model model) {
        model.addAttribute("spotsCount", fishingSpotRepository.count());
        model.addAttribute("reportsCount", fishingReportRepository.count());
        model.addAttribute("chunksCount", chunkRepository.count());
    }
}
