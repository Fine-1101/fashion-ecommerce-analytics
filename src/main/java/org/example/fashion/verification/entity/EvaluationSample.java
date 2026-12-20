package org.example.fashion.verification.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("evaluation_sample")
public class EvaluationSample {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long runId;
    private String sampleNo;
    private String question;
    private String referenceAnswer;
    private String userFeedback;
    private LocalDateTime createdAt;
}
