package org.example.fashion.verification;

import java.util.List;
import org.example.fashion.document.DocumentQueryService;
import org.example.fashion.verification.dto.*;
import org.springframework.stereotype.Service;

@Service
public class TraceServiceImpl implements TraceService {
    private final VerificationServiceImpl verification;
    private final DocumentQueryService documents;

    public TraceServiceImpl(VerificationServiceImpl verification, DocumentQueryService documents) {
        this.verification = verification;
        this.documents = documents;
    }

    @Override
    public List<TraceRow> find(Long versionId, Long requirementId, Long caseId, Long chunkId) {
        int selectors = (requirementId == null ? 0 : 1) + (caseId == null ? 0 : 1) + (chunkId == null ? 0 : 1);
        if (selectors != 1) throw VerificationServiceImpl.error(400, "需求、测试、来源只能选择一项");
        var version = verification.approved(versionId);
        var cases = verification.getCases(versionId);
        var results = verification.getResults(versionId);
        return version.requirements().stream().filter(r ->
                requirementId != null && requirementId.equals(r.requirementId())
                || chunkId != null && r.sources().stream().anyMatch(s -> chunkId.equals(s.chunkId()))
                || caseId != null && cases.stream().anyMatch(c -> caseId.equals(c.caseId())
                        && c.mappings().stream().anyMatch(m -> r.requirementId().equals(m.requirementId()))))
                .map(r -> new TraceRow(versionId, r.requirementId(), r.code(), r.sources(),
                        documents.locate(versionId, r.requirementId()),
                        cases.stream().flatMap(c -> c.mappings().stream()
                                .filter(m -> r.requirementId().equals(m.requirementId()))
                                .map(m -> new TraceTest(c.caseId(), m.acceptanceCode(), m.criterion(),
                                        results.stream().filter(x -> x.caseId().equals(c.caseId())).toList())))
                                .toList())).toList();
    }
}
