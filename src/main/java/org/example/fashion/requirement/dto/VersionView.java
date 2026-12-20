package org.example.fashion.requirement.dto;

import java.util.List;
import java.time.LocalDateTime;

public record VersionView(
        Long versionId,
        Long runId,
        String versionNo,
        Long parentId,
        String state,
        String scopeNote,
        String approvedBy,
        LocalDateTime approvedAt,
        List<RequirementView> requirements,
        List<RelationView> relations,
        List<IssueView> issues,
        List<ReviewView> reviews) {
}
