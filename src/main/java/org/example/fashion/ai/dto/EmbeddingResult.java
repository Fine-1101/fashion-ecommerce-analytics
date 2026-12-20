package org.example.fashion.ai.dto;

import java.util.List;

public record EmbeddingResult(
        Long callId,
        String model,
        List<Double> vector) {
}
