package org.example.fashion.verification.dto;

import java.util.List;
import java.util.Map;

public record CaseView(
        Long caseId,
        Long versionId,
        String code,
        String preconditionText,
        String inputText,
        String steps,
        String expected,
        List<AcceptanceMapping> mappings) {
}
