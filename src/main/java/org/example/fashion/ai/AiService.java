package org.example.fashion.ai;

import org.example.fashion.ai.dto.ModelResult;
import org.example.fashion.ai.dto.EmbeddingResult;
import org.example.fashion.ai.dto.ImageFeatures;
import org.example.fashion.material.dto.Evidence;
import java.util.List;

public interface AiService {
    ModelResult generate(Long runId, String agentName, String prompt, List<Evidence> evidence);

    ImageFeatures recognize(Long runId, Long imageId, byte[] content, String mediaType);

    EmbeddingResult embed(Long runId, String text);
}
