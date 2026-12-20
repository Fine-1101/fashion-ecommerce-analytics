package org.example.fashion.document;

import org.example.fashion.document.dto.ExportView;
import java.util.List;

public interface DocumentService {
    List<ExportView> generate(Long versionId, List<String> types);
}
