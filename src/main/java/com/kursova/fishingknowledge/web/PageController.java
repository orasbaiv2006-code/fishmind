package com.kursova.fishingknowledge.web;

import com.kursova.fishingknowledge.domain.Chunk;
import com.kursova.fishingknowledge.repository.ChunkRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.util.UriUtils;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Controller
public class PageController {

    private static final Pattern COORDINATES_PATTERN = Pattern.compile(
            "Координати:\\s*\\[?(-?\\d+(?:\\.\\d+)?),\\s*(-?\\d+(?:\\.\\d+)?)"
    );

    private final ChunkRepository chunkRepository;
    private final ManualNoteService manualNoteService;
    private final ImageUploadService imageUploadService;

    public PageController(
            ChunkRepository chunkRepository,
            ManualNoteService manualNoteService,
            ImageUploadService imageUploadService
    ) {
        this.chunkRepository = chunkRepository;
        this.manualNoteService = manualNoteService;
        this.imageUploadService = imageUploadService;
    }

    @GetMapping("/")
    public String home(Model model) {
        model.addAttribute("spotsCount", chunkRepository.countFishingSpotChunks());
        model.addAttribute("reportsCount", chunkRepository.countBySubdomainOrDocType("report", "report"));
        model.addAttribute("chunksCount", chunkRepository.count());
        return "home";
    }

    @GetMapping("/spots")
    public String spots(Model model) {
        List<SpotCard> spots = chunkRepository.findFishingSpotChunks()
                .stream()
                .map(PageController::toSpotCard)
                .toList();
        model.addAttribute("spots", spots);
        return "spots";
    }

    @GetMapping("/reports")
    public String reports(Model model) {
        model.addAttribute("reports", chunkRepository.findBySubdomainOrDocTypeOrderByDocIdAsc("report", "report"));
        return "reports";
    }

    @GetMapping("/knots")
    public String knots(Model model) {
        model.addAttribute("knots", chunkRepository.findBySubdomainOrderByDocIdAsc("knot"));
        return "knots";
    }

    @GetMapping("/add")
    public String add(Model model) {
        if (!model.containsAttribute("note")) {
            model.addAttribute("note", new AddNoteForm());
        }
        return "add-note";
    }

    @PostMapping("/add")
    public String saveNote(
            @ModelAttribute("note") AddNoteForm form,
            @RequestParam(value = "imageFile", required = false) MultipartFile imageFile,
            RedirectAttributes redirectAttributes
    ) {
        try {
            String uploadedImageUrl = imageUploadService.saveImage(imageFile);
            if (uploadedImageUrl != null) {
                form.setUploadedImageUrl(uploadedImageUrl);
            }
            String docId = manualNoteService.save(form);
            redirectAttributes.addFlashAttribute("noteSaved", "Нотатку збережено та одразу проіндексовано: " + docId);
            return "redirect:" + sectionPath(form);
        } catch (RuntimeException exception) {
            redirectAttributes.addFlashAttribute("note", form);
            redirectAttributes.addFlashAttribute("noteError", exception.getMessage());
            return "redirect:/add";
        }
    }

    @GetMapping("/edit/{id}")
    public String edit(@PathVariable String id, Model model, RedirectAttributes redirectAttributes) {
        return findChunk(id)
                .map(chunk -> {
                    model.addAttribute("note", manualNoteService.toForm(chunk));
                    model.addAttribute("editing", true);
                    return "add-note";
                })
                .orElseGet(() -> {
                    redirectAttributes.addFlashAttribute("noteError", "Запис для редагування не знайдено.");
                    return "redirect:/knots";
                });
    }

    @GetMapping("/delete/{id}")
    public String delete(
            @PathVariable String id,
            RedirectAttributes redirectAttributes
    ) {
        Optional<Chunk> chunk = findChunk(id);
        String redirectPath = chunk.map(this::sectionPath).orElse("/");
        if (chunk.isPresent()) {
            chunkRepository.deleteById(chunk.get().getId());
            redirectAttributes.addFlashAttribute("noteSaved", "Запис видалено.");
        } else {
            redirectAttributes.addFlashAttribute("noteError", "Запис для видалення не знайдено.");
        }
        return "redirect:" + redirectPath;
    }

    private Optional<Chunk> findChunk(String id) {
        try {
            return chunkRepository.findById(UUID.fromString(id));
        } catch (IllegalArgumentException exception) {
            return chunkRepository.findFirstByDocId(id);
        }
    }

    private String sectionPath(AddNoteForm form) {
        if (form.isSpot()) {
            return "/spots";
        }
        if ("report".equals(form.getType())) {
            return "/reports";
        }
        if (form.isKnotGuide()) {
            return "/knots";
        }
        return "/search?query=" + UriUtils.encode(form.searchTitle(), StandardCharsets.UTF_8);
    }

    private String sectionPath(Chunk chunk) {
        String sectionType = chunk.getSubdomain() == null || "manual".equals(chunk.getSubdomain())
                ? chunk.getDocType()
                : chunk.getSubdomain();
        String normalizedSectionType = sectionType == null ? "" : sectionType.toLowerCase();
        return switch (normalizedSectionType) {
            case "spot" -> "/spots";
            case "spots" -> "/spots";
            case "location" -> "/spots";
            case "report" -> "/reports";
            case "knot" -> "/knots";
            default -> "/search?query=" + UriUtils.encode(chunk.getDocId(), StandardCharsets.UTF_8);
        };
    }

    private static SpotCard toSpotCard(Chunk chunk) {
        Matcher matcher = COORDINATES_PATTERN.matcher(chunk.getContent() == null ? "" : chunk.getContent());
        if (matcher.find()) {
            return new SpotCard(
                    chunk.getId(),
                    chunk.getDocId(),
                    chunk.getFilePath(),
                    chunk.getContent(),
                    matcher.group(1),
                    matcher.group(2)
            );
        }
        return new SpotCard(chunk.getId(), chunk.getDocId(), chunk.getFilePath(), chunk.getContent(), null, null);
    }

    public record SpotCard(UUID id, String docId, String filePath, String content, String latitude, String longitude) {

        public boolean hasCoordinates() {
            return latitude != null && longitude != null;
        }

        public String mapsUrl() {
            return hasCoordinates()
                    ? "https://www.google.com/maps/search/?api=1&query=%s,%s".formatted(latitude, longitude)
                    : "";
        }
    }
}
