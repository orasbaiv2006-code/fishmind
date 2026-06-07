package com.kursova.fishingknowledge.web;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Path;

@Configuration
public class UploadsResourceConfig implements WebMvcConfigurer {

    private static final Path PROJECT_ROOT = Path.of("").toAbsolutePath().normalize();
    private static final Path SOURCE_UPLOAD_DIRECTORY = PROJECT_ROOT.resolve(Path.of("src", "main", "resources", "static", "uploads"));
    private static final Path RUNTIME_UPLOAD_DIRECTORY = PROJECT_ROOT.resolve(Path.of("target", "classes", "static", "uploads"));

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/uploads/**")
                .addResourceLocations(
                        resourceLocation(SOURCE_UPLOAD_DIRECTORY),
                        resourceLocation(RUNTIME_UPLOAD_DIRECTORY)
                );
    }

    private String resourceLocation(Path directory) {
        String location = directory.toUri().toString();
        return location.endsWith("/") ? location : location + "/";
    }
}
