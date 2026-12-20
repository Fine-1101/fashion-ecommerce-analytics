package org.example.fashion.workflow.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("workflow_run")
public class WorkflowRun {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String currentStep;
    private String state;
    private LocalDateTime createdAt;
}
