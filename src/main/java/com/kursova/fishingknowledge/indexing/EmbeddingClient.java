package com.kursova.fishingknowledge.indexing;

import java.util.List;

public interface EmbeddingClient {

    List<List<Double>> embed(List<String> texts);

    String model();
}
