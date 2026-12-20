package org.example.fashion.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("ai_call_log")
public class AiCallLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long runId;
    private String agentName;
    private String callKind;
    private String targetName;
    private String endpoint;
    private String requestBody;
    private String contextJson;
    private String responseBody;
    private String branchNote;
    private Long durationMs;
    private String state;
    private String failureReason;
    private LocalDateTime createdAt;
}
