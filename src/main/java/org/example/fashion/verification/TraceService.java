package org.example.fashion.verification;

import org.example.fashion.verification.dto.TraceRow;
import java.util.List;

public interface TraceService {
    List<TraceRow> find(Long versionId, Long requirementId, Long caseId, Long chunkId);
}
