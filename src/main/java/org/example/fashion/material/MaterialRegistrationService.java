package org.example.fashion.material;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.example.fashion.common.PageResult;
import org.example.fashion.common.States;
import org.example.fashion.material.dto.MaterialView;
import org.example.fashion.material.dto.TextMaterial;
import org.example.fashion.material.entity.Material;
import org.example.fashion.material.mapper.MaterialMapper;
import org.example.fashion.workflow.WorkflowService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class MaterialRegistrationService {
    private final MaterialMapper materials;
    private final WorkflowService workflow;

    public MaterialView register(Long runId, TextMaterial input) {
        workflow.get(runId);
        if (input.sourceDate() == null || Stream.of(input.code(), input.revision(), input.sourceType(),
                input.title(), input.sourceRef(), input.accessScope(), input.ownerName(), input.rawText())
                .anyMatch(value -> value == null || value.isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请填写原文及完整的来源信息");
        }
        var m = new Material();
        m.setRunId(runId);
        m.setCode(input.code());
        m.setRevision(input.revision());
        m.setSourceType(input.sourceType());
        m.setTitle(input.title());
        m.setSourceRef(input.sourceRef());
        m.setSourceDate(input.sourceDate());
        m.setAccessScope(input.accessScope());
        m.setOwnerName(input.ownerName());
        m.setSimulationBasis(input.simulationBasis());
        m.setRawText(input.rawText());
        m.setImportState(States.Import.PENDING.name());
        materials.insert(m);
        return MaterialView.of(m);
    }

    public MaterialView detail(Long runId, Long materialId) {
        var m = materials.selectById(materialId);
        if (m == null || !runId.equals(m.getRunId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "当前任务中未找到该资料");
        }
        return MaterialView.of(m);
    }

    public PageResult<MaterialView> list(Long runId, int page, int pageSize) {
        workflow.get(runId);
        if (page < 1 || pageSize < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "页码和每页条数必须大于零");
        }
        var query = Wrappers.lambdaQuery(Material.class).eq(Material::getRunId, runId);
        long total = materials.selectCount(query);
        query.orderByDesc(Material::getId).last("LIMIT " + pageSize + " OFFSET " + (page - 1L) * pageSize);
        var records = materials.selectList(query).stream().map(MaterialView::of).toList();
        return new PageResult<>(records, total, page, pageSize);
    }
}
