package org.example.fashion.requirement.dto;


public record SourceView(
        Long chunkId,
        String quoteText,
        String locator) {
}
