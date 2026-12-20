package org.example.fashion.requirement.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("requirement")
public class Requirement {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long versionId;
    private String code;
    private String kind;
    private String actor;
    private String description;
    private String modelExplanation;
    private String goal;
    private String scenario;
    private String constraintsText;
    private String flowJson;
    private String qualityJson;
    private String impact;
    private String priority;
    private String priorityReason;
    private String acceptance;
    private String reviewState;
    private LocalDateTime createdAt;
}
