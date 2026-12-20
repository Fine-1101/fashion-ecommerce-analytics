package org.example.fashion.requirement.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("issue_requirement")
public class IssueRequirement {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long issueId;
    private Long requirementId;
    private LocalDateTime createdAt;
}
