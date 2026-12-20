package org.example.fashion.requirement.dto;

import java.time.LocalDateTime;

public record ReviewView(
        Long reviewId,
        Long versionId,
        Long requirementId,
        String reviewer,
        String decision,
        String note,
        String changesJson,
        LocalDateTime createdAt) {
}
