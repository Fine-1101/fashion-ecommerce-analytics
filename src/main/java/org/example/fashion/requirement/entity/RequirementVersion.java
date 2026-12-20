package org.example.fashion.requirement.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("requirement_version")
public class RequirementVersion {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long runId;
    private String versionNo;
    private Long parentId;
    private String scopeNote;
    private String state;
    private String approvedBy;
    private LocalDateTime approvedAt;
    private LocalDateTime createdAt;
}
