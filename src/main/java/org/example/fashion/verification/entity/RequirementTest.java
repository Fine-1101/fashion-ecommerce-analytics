package org.example.fashion.verification.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("requirement_test")
public class RequirementTest {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long requirementId;
    private Long caseId;
    private String acceptanceCode;
    private String criterion;
    private LocalDateTime createdAt;
}
