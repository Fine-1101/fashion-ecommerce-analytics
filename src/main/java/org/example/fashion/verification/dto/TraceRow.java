package org.example.fashion.verification.dto;

import org.example.fashion.document.dto.SectionView;
import org.example.fashion.requirement.dto.SourceView;
import java.util.List;

public record TraceRow(
        Long versionId,
        Long requirementId,
        String code,
        List<SourceView> sources,
        List<SectionView> sections,
        List<TraceTest> tests) {
}
