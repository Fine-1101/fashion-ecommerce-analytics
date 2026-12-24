package org.example.fashion.document;

import java.util.List;
import org.example.fashion.document.dto.SectionView;
import org.example.fashion.document.entity.DocumentExport;
import org.example.fashion.document.entity.DocumentRequirement;
import org.example.fashion.document.mapper.DocumentExportMapper;
import org.example.fashion.document.mapper.DocumentRequirementMapper;
import org.springframework.stereotype.Service;
import static com.baomidou.mybatisplus.core.toolkit.Wrappers.lambdaQuery;

@Service
public class DocumentQueryServiceImpl implements DocumentQueryService {
    private final DocumentExportMapper exports;
    private final DocumentRequirementMapper mappings;

    public DocumentQueryServiceImpl(DocumentExportMapper exports, DocumentRequirementMapper mappings) {
        this.exports = exports;
        this.mappings = mappings;
    }

    @Override
    public List<SectionView> locate(Long versionId, Long requirementId) {
        var documents = exports.selectList(lambdaQuery(DocumentExport.class)
                .eq(DocumentExport::getVersionId, versionId));
        if (documents.isEmpty()) return List.of();
        var ids = documents.stream().map(DocumentExport::getId).toList();
        return mappings.selectList(lambdaQuery(DocumentRequirement.class)
                .eq(DocumentRequirement::getRequirementId, requirementId)
                .in(DocumentRequirement::getDocumentId, ids)).stream()
                .map(link -> new SectionView(link.getDocumentId(), documents.stream()
                        .filter(d -> d.getId().equals(link.getDocumentId())).findFirst().orElseThrow().getDocType(),
                        link.getSectionRef())).toList();
    }
}
