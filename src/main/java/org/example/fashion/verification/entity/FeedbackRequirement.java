package org.example.fashion.verification.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("feedback_requirement")
public class FeedbackRequirement {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long feedbackId;
    private Long requirementId;
    private LocalDateTime createdAt;
}
