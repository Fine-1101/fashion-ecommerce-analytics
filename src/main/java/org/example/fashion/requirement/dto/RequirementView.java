package org.example.fashion.requirement.dto;

import java.util.List;
import java.util.Map;

public record RequirementView(
        Long requirementId,
        Long versionId,
        String code,
        String kind,
        String actor,
        String description,
        String goal,
        String scenario,
        String modelExplanation,
        String constraintsText,
        Map<String, Object> flowJson,
        Map<String, Object> qualityJson,
        String impact,
        String priority,
        String priorityReason,
        String acceptance,
        String reviewState,
        List<SourceView> sources) {
}
