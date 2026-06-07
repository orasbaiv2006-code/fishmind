package com.kursova.fishingknowledge.indexing;

import java.util.List;
import java.util.stream.Collectors;

public final class PgVectorFormatter {

    private PgVectorFormatter() {
    }

    public static String format(List<Double> embedding) {
        return embedding.stream()
                .map(String::valueOf)
                .collect(Collectors.joining(",", "[", "]"));
    }
}
