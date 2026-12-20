package org.example.fashion.requirement.dto;

import java.util.List;

public record IssueView(
        Long issueId,
        Long versionId,
        String issueType,
        String description,
        String evidence,
        String confidenceBasis,
        String impact,
        String optionsText,
        String reply,
        String state,
        List<Long> requirementIds) {
}
