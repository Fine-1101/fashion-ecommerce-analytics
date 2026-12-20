package org.example.fashion.verification.dto;


public record AcceptanceMapping(
        Long requirementId,
        String acceptanceCode,
        String criterion) {
}
