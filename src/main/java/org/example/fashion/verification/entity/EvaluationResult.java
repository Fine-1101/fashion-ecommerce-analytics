package org.example.fashion.verification.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("evaluation_result")
public class EvaluationResult {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long sampleId;
    private String strategy;
    private Integer roundNo;
    private Long callId;
    private String qualityJson;
    private Long elapsedMs;
    private String analysisNote;
    private LocalDateTime createdAt;
}
