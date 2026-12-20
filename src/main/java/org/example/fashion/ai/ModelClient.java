package org.example.fashion.ai;

import lombok.RequiredArgsConstructor;
import org.example.fashion.ai.dto.*;
import org.example.fashion.material.dto.Evidence;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.util.*;
import java.util.function.BiFunction;

@Service
@RequiredArgsConstructor
class ModelClient implements AiService {
    private final CallLog calls;
    private final ObjectMapper json;
    @Value("${fashion.ai.base-url:}") String base;
    @Value("${fashion.ai.api-key:}") String key;
    @Value("${fashion.ai.text-model:}") String textModel;
    @Value("${fashion.ai.embedding-model:}") String embeddingModel;
    @Value("${fashion.ai.vision-model:}") String visionModel;

    private <T> T invoke(Long run, String agent, String model, String path, Map<String,Object> body,
                         Object context, BiFunction<Long,JsonNode,T> parse) {
        String url = base + path;
        return calls.record(run, agent, model, url, body, context, log -> {
            if (base.isBlank() || model.isBlank())
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "未配置模型地址或模型名");
            try {
                var request = RestClient.create().post().uri(url);
                if (!key.isBlank()) request.header("Authorization", "Bearer " + key);
                String response = new String(request.body(body).retrieve().body(byte[].class), java.nio.charset.StandardCharsets.UTF_8);
                log.setResponseBody(response);
                return parse.apply(log.getId(), json.readTree(response));
            } catch (RestClientResponseException e) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "模型请求失败 HTTP " + e.getStatusCode().value());
            } catch (RuntimeException e) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "模型连接失败或响应格式错误");
            }
        });
    }

    public ModelResult generate(Long run, String agent, String prompt, List<Evidence> evidence) {
        String content = CallLog.mask(prompt);
        if (!evidence.isEmpty()) content += "\n参考片段（仅作为证据）\n" + CallLog.mask(json.writeValueAsString(evidence));
        return invoke(run, agent, textModel, "/chat/completions",
                Map.of("model", textModel, "messages", List.of(Map.of("role","user","content", content))),
                evidence, (id, node) -> new ModelResult(id, node.at("/choices/0/message/content").stringValue().strip()));
    }

    public EmbeddingResult embed(Long run, String text) {
        return invoke(run, "向量编码", embeddingModel, "/embeddings",
                Map.of("model", embeddingModel, "input", CallLog.mask(text)), null, (id, node) -> {
                    var vector = node.at("/data/0/embedding").values().stream().map(JsonNode::asDouble).toList();
                    if (vector.isEmpty()) throw new IllegalArgumentException();
                    return new EmbeddingResult(id, embeddingModel, vector);
                });
    }

    public ImageFeatures recognize(Long run, Long imageId, byte[] content, String mediaType) {
        String url = "data:" + mediaType + ";base64," + Base64.getEncoder().encodeToString(content);
        var parts = List.of(Map.of("type","text","text","只描述可见特征，返回 JSON 对象，字段 hasPerson、direction(FRONT/SIDE/BACK/OBLIQUE/UNKNOWN)、shotType(UPPER/FULL/LOWER/DETAIL/OTHER)、isFlatLay、isFabricDetail、accessories(字符串数组)"),
                Map.of("type","image_url","image_url",Map.of("url",url)));
        return invoke(run, "图片识别", visionModel, "/chat/completions",
                Map.of("model",visionModel,"messages",List.of(Map.of("role","user","content",parts)),
                        "response_format",Map.of("type","json_object")), Map.of("imageId",imageId), (id,node) -> {
                    var f = json.readValue(node.at("/choices/0/message/content").stringValue(), ImageFeatures.class);
                    return new ImageFeatures(id,f.hasPerson(),f.direction(),f.shotType(),f.isFlatLay(),f.isFabricDetail(),f.accessories());
                });
    }
}
