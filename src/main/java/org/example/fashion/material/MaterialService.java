package org.example.fashion.material;

import org.example.fashion.material.dto.Evidence;
import java.util.List;

public interface MaterialService {
    List<Evidence> search(Long runId, String question, int limit);

    Evidence locate(Long chunkId);
}
