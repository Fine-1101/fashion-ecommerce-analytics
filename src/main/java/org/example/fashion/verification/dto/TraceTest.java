package org.example.fashion.verification.dto;

import java.util.List;

public record TraceTest(
        Long caseId,
        String acceptanceCode,
        String criterion,
        List<ResultView> results) {
}
