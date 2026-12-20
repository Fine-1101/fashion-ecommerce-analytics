package org.example.fashion.document;

import org.example.fashion.document.dto.SectionView;
import java.util.List;

public interface DocumentQueryService {
    List<SectionView> locate(Long versionId, Long requirementId);
}
