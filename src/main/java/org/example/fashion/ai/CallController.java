package org.example.fashion.ai;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.example.fashion.ai.entity.AiCallLog;
import org.example.fashion.ai.mapper.AiCallLogMapper;
import org.example.fashion.common.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import java.time.format.DateTimeFormatter;
import java.util.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/runs/{runId}/calls")
class CallController {
    private final AiCallLogMapper logs;
    private final ObjectMapper json;

    private Map<String,Object> view(AiCallLog l, boolean detail) {
        var row = new LinkedHashMap<String,Object>();
        row.put("callId", l.getId().toString());
        row.put("runId", l.getRunId().toString());
        row.put("createdAt", l.getCreatedAt().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        row.put("agentName", l.getAgentName());
        row.put("callKind", l.getCallKind());
        row.put("targetName", l.getTargetName());
        row.put("durationMs", l.getDurationMs());
        row.put("state", l.getState());
        if (detail) {
            row.put("endpoint", l.getEndpoint());
            row.put("requestBody", l.getRequestBody());
            row.put("contextJson", l.getContextJson());
            row.put("responseBody", l.getResponseBody());
            row.put("branchNote", l.getBranchNote());
            row.put("failureReason", l.getFailureReason());
        }
        return row;
    }

    @GetMapping
    ApiResponse<?> list(@PathVariable Long runId, @RequestParam(defaultValue="1") int page,
                        @RequestParam(defaultValue="20") int pageSize) {
        if (page < 1 || pageSize < 1) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"分页参数无效");
        var query = Wrappers.lambdaQuery(AiCallLog.class).eq(AiCallLog::getRunId, runId);
        long count = logs.selectCount(query);
        var rows = logs.selectList(query.orderByDesc(AiCallLog::getId)
                .last("LIMIT " + pageSize + " OFFSET " + (page-1L)*pageSize));
        return ApiResponse.ok(new PageResult<>(rows.stream().map(l -> view(l,false)).toList(),count,page,pageSize));
    }

    @GetMapping("/{callId}")
    ApiResponse<?> detail(@PathVariable Long runId, @PathVariable Long callId) {
        var log = logs.selectById(callId);
        if (log == null || !runId.equals(log.getRunId()))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,"未找到调用记录");
        return ApiResponse.ok(view(log,true));
    }

    @GetMapping(value="/export", produces="application/x-ndjson;charset=UTF-8")
    ResponseEntity<String> export(@PathVariable Long runId) {
        var output = new StringBuilder();
        for (var log : logs.selectList(Wrappers.lambdaQuery(AiCallLog.class)
                .eq(AiCallLog::getRunId,runId).orderByAsc(AiCallLog::getId)))
            output.append(json.writeValueAsString(view(log,true))).append('\n');
        return ResponseEntity.ok().header("Content-Disposition","attachment; filename=calls-" + runId + ".jsonl")
                .body(output.toString());
    }
}
