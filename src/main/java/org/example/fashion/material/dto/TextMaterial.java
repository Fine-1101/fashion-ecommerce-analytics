package org.example.fashion.material.dto;

import java.time.LocalDate;

public record TextMaterial(String code, String revision, String sourceType, String title,
                           String sourceRef, LocalDate sourceDate, String accessScope,
                           String ownerName, String simulationBasis, String rawText) {
}
