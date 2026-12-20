package org.example.fashion.verification.dto;

import java.time.LocalDateTime;

public record ResultView(
        Long resultId,
        Long caseId,
        String methodName,
        String actual,
        String outcome,
        String evidencePath,
        LocalDateTime createdAt) {
}
