package org.example.fashion.ai;

import lombok.RequiredArgsConstructor;
import org.example.fashion.ai.entity.AiCallLog;
import org.example.fashion.ai.mapper.AiCallLogMapper;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import java.util.function.Function;

@Service
@RequiredArgsConstructor
public class CallLog {
    private final AiCallLogMapper logs;
    private final ObjectMapper json;

    public static String mask(String text) {
        return text.replaceAll("(?i)((?:api[_-]?key|password|token|secret|密钥|密码|令牌|姓名|联系人|地址|ownerName)\\\\\"\\s*:\\s*\\\\\")[^\\\\\"]+", "$1***")
                .replaceAll("(?i)Bearer\\s+[^\\s\",}]+|sk-[\\w-]+|[\\w.+-]+@[\\w.-]+|(?<!\\d)(?:\\d{17}[\\dXx]|1[3-9]\\d{9})(?!\\d)", "***")
                .replaceAll("(?i)((?:api[_-]?key|password|token|secret|authorization|密钥|密码|令牌|姓名|联系人|地址|ownerName)[\"']?\\s*[:=：]\\s*[\"']?)[^\"'\\s,，。}]+", "$1***")
                .replaceAll("data:image/[^;]+;base64,[A-Za-z0-9+/=]+", "[图片]");
    }

    public <T> T record(Long run, String agent, String target, String endpoint, Object input,
                        Object context, Function<AiCallLog,T> action) {
        var log = new AiCallLog();
        log.setRunId(run);
        log.setAgentName(mask(agent));
        log.setTargetName(mask(target));
        log.setCallKind(endpoint == null ? "TOOL" : "MODEL");
        if (endpoint != null) log.setEndpoint(mask(endpoint.split("\\?")[0].replaceFirst("//[^/]+@", "//")));
        log.setRequestBody(mask(json.writeValueAsString(input)));
        if (context != null) log.setContextJson(mask(json.writeValueAsString(context)));
        log.setState("RUNNING");
        logs.insert(log);
        long start = System.nanoTime();
        try {
            T result = action.apply(log);
            if (log.getResponseBody() == null) log.setResponseBody(json.writeValueAsString(result));
            log.setState("SUCCESS");
            return result;
        } catch (RuntimeException e) {
            log.setState("FAILED");
            log.setFailureReason(e instanceof ResponseStatusException r ? mask(String.valueOf(r.getReason())) : "执行失败，请检查输入和服务配置");
            throw e;
        } finally {
            if (log.getResponseBody() != null) log.setResponseBody(mask(log.getResponseBody()));
            log.setDurationMs((System.nanoTime() - start) / 1000000);
            logs.updateById(log);
        }
    }
}
