package org.example.fashion.ai.dto;

import java.util.List;

public record ImageFeatures(
        Long callId,
        boolean hasPerson,
        String direction,
        String shotType,
        boolean isFlatLay,
        boolean isFabricDetail,
        List<String> accessories) {
}
