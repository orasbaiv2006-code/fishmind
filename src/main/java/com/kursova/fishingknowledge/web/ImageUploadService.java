package com.kursova.fishingknowledge.web;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
public class ImageUploadService {

    private static final Path PROJECT_ROOT = Path.of("").toAbsolutePath().normalize();
    private static final Path SOURCE_UPLOAD_DIRECTORY = PROJECT_ROOT.resolve(Path.of("src", "main", "resources", "static", "uploads"));
    private static final Path RUNTIME_UPLOAD_DIRECTORY = PROJECT_ROOT.resolve(Path.of("target", "classes", "static", "uploads"));
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(".jpg", ".jpeg", ".png", ".gif", ".webp");

    public String saveImage(MultipartFile imageFile) {
        if (imageFile == null || imageFile.isEmpty()) {
            return null;
        }
        if (imageFile.getContentType() == null || !imageFile.getContentType().startsWith("image/")) {
            throw new IllegalArgumentException("Можна завантажувати тільки файли зображень.");
        }

        String extension = extensionFrom(imageFile);
        String filename = UUID.randomUUID() + extension;

        try {
            Files.createDirectories(SOURCE_UPLOAD_DIRECTORY);
            Path sourceFile = SOURCE_UPLOAD_DIRECTORY.resolve(filename);
            try (InputStream inputStream = imageFile.getInputStream()) {
                Files.copy(inputStream, sourceFile, StandardCopyOption.REPLACE_EXISTING);
            }
            mirrorToRuntimeDirectory(sourceFile, filename);
            return "/uploads/" + filename;
        } catch (IOException exception) {
            throw new IllegalStateException("Не вдалося зберегти завантажене фото.", exception);
        }
    }

    private void mirrorToRuntimeDirectory(Path sourceFile, String filename) throws IOException {
        Files.createDirectories(RUNTIME_UPLOAD_DIRECTORY);
        Files.copy(sourceFile, RUNTIME_UPLOAD_DIRECTORY.resolve(filename), StandardCopyOption.REPLACE_EXISTING);
    }

    private String extensionFrom(MultipartFile imageFile) {
        String originalFilename = imageFile.getOriginalFilename();
        if (originalFilename != null) {
            int dotIndex = originalFilename.lastIndexOf('.');
            if (dotIndex >= 0) {
                String extension = originalFilename.substring(dotIndex).toLowerCase(Locale.ROOT);
                if (ALLOWED_EXTENSIONS.contains(extension)) {
                    return extension;
                }
            }
        }

        String contentType = imageFile.getContentType();
        if ("image/png".equals(contentType)) {
            return ".png";
        }
        if ("image/gif".equals(contentType)) {
            return ".gif";
        }
        if ("image/webp".equals(contentType)) {
            return ".webp";
        }
        return ".jpg";
    }
}
