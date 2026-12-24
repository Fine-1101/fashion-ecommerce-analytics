package org.example.fashion.verification;

import org.example.fashion.common.ApiResponse;
import org.springframework.core.MethodParameter;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.node.ArrayNode;

@RestControllerAdvice(basePackages = {"org.example.fashion.document", "org.example.fashion.verification"})
public class ModuleHttpAdvice implements ResponseBodyAdvice<Object> {
    private final ObjectMapper json;

    public ModuleHttpAdvice(ObjectMapper json) {
        this.json = json;
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiResponse<Object>> state(ResponseStatusException ex) {
        int code = ex.getStatusCode().value();
        return ResponseEntity.status(code).body(new ApiResponse<>(code, ex.getReason(), null));
    }

    @ExceptionHandler(org.springframework.dao.DuplicateKeyException.class)
    public ResponseEntity<ApiResponse<Object>> duplicate() {
        return ResponseEntity.status(409).body(new ApiResponse<>(409, "相同业务记录已经存在，请刷新后查看", null));
    }

    @ExceptionHandler({
            org.springframework.http.converter.HttpMessageNotReadableException.class,
            org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,
            org.springframework.web.bind.MissingServletRequestParameterException.class
    })
    public ResponseEntity<ApiResponse<Object>> malformed() {
        return ResponseEntity.badRequest().contentType(MediaType.APPLICATION_JSON)
                .body(new ApiResponse<>(400, "请求参数格式不符", null));
    }

    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    public ResponseEntity<ApiResponse<Object>> integrity() {
        return ResponseEntity.status(409).contentType(MediaType.APPLICATION_JSON)
                .body(new ApiResponse<>(409, "关联记录不存在或当前状态不允许保存，请刷新后重试", null));
    }

    @Override
    public boolean supports(MethodParameter method, Class<? extends HttpMessageConverter<?>> converter) {
        return ApiResponse.class.isAssignableFrom(method.getParameterType());
    }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter method, MediaType contentType,
            Class<? extends HttpMessageConverter<?>> converter, ServerHttpRequest request, ServerHttpResponse response) {
        JsonNode node = json.valueToTree(body);
        stringifyIds(node);
        return node;
    }

    private void stringifyIds(JsonNode node) {
        if (node instanceof ObjectNode object) {
            for (String key : object.propertyNames().stream().toList()) {
                var value = object.get(key);
                if (value.isNumber() && ("id".equals(key) || key.endsWith("Id"))) {
                    object.put(key, value.asString());
                } else if (key.endsWith("Ids") && value instanceof ArrayNode ids) {
                    var converted = json.createArrayNode();
                    for (var id : ids) {
                        if (id.isNumber()) converted.add(id.asString());
                        else converted.add(id);
                    }
                    object.set(key, converted);
                } else if (value.isString() && key.endsWith("At") && value.asString().contains("T")) {
                    object.put(key, java.time.LocalDateTime.parse(value.asString()).format(
                            java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
                } else {
                    stringifyIds(value);
                }
            }
        } else if (node instanceof ArrayNode array) {
            for (var value : array) stringifyIds(value);
        }
    }
}
