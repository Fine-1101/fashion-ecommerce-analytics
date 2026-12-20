package org.example.fashion.workflow;

import org.example.fashion.requirement.dto.VersionView;

public interface RequirementSteps {
    VersionView execute(Long runId, String stepCode, Long versionId, String question);
}
