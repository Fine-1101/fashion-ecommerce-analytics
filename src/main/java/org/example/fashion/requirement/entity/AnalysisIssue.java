package org.example.fashion.requirement.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("analysis_issue")
public class AnalysisIssue {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long versionId;
    private String issueType;
    private String description;
    private String evidence;
    private String confidenceBasis;
    private String impact;
    private String optionsText;
    private String reply;
    private String state;
    private LocalDateTime createdAt;
}
