package com.kursova.fishingknowledge.gitlab;

import java.util.List;

public record CompareResult(
        List<String> changedPaths,
        List<String> removedPaths
) {
}
