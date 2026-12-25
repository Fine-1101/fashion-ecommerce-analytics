package org.example.fashion.requirement;

import org.example.fashion.requirement.dto.VersionView;

public interface RequirementService {
    VersionView getApprovedVersion(Long versionId);
}
