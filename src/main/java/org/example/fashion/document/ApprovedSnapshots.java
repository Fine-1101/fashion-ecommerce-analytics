package org.example.fashion.document;

import java.util.HashSet;
import org.example.fashion.requirement.RequirementService;
import org.example.fashion.requirement.dto.VersionView;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class ApprovedSnapshots {
    private final ObjectProvider<RequirementService> requirements;

    public ApprovedSnapshots(ObjectProvider<RequirementService> requirements) {
        this.requirements = requirements;
    }

    public VersionView get(Long versionId) {
        if (versionId == null || versionId <= 0) throw error(400, "请选择有效版本");
        var service = requirements.getIfAvailable();
        if (service == null) throw error(503, "批准版本服务尚未接入");
        var version = service.getApprovedVersion(versionId);
        if (version == null || !versionId.equals(version.versionId()) || !"APPROVED".equals(version.state())
                || version.requirements() == null || version.issues() == null
                || version.reviews() == null || version.relations() == null) {
            throw error(409, "请提供指定版本的完整批准快照");
        }
        var ids = new HashSet<Long>();
        var codes = new HashSet<String>();
        for (var item : version.requirements()) {
            if (item == null || item.requirementId() == null || item.code() == null || item.sources() == null
                    || item.sources().stream().anyMatch(source -> source == null || source.chunkId() == null)
                    || !versionId.equals(item.versionId()) || !ids.add(item.requirementId()) || !codes.add(item.code())) {
                throw error(409, "快照包含重复或跨版本需求");
            }
        }
        if (version.issues().stream().anyMatch(i -> i == null || !versionId.equals(i.versionId())
                    || i.requirementIds() == null || !ids.containsAll(i.requirementIds()))
                || version.reviews().stream().anyMatch(r -> r == null || !versionId.equals(r.versionId())
                    || r.requirementId() != null && !ids.contains(r.requirementId()))
                || version.relations().stream().anyMatch(r -> r == null || !ids.contains(r.fromId()) || !ids.contains(r.toId()))) {
            throw error(409, "快照包含跨版本的问题、审核或关系");
        }
        return version;
    }

    private ResponseStatusException error(int status, String message) {
        return new ResponseStatusException(HttpStatus.valueOf(status), message);
    }
}
