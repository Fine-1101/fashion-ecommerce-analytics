package org.example.fashion.material.dto;


public record Evidence(
        Long chunkId,
        Long materialId,
        String code,
        String revision,
        String locator,
        String cleanedText,
        Double score) {
}
