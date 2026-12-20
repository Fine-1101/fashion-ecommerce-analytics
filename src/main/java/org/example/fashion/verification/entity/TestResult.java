package org.example.fashion.verification.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("test_result")
public class TestResult {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long caseId;
    private String methodName;
    private String actual;
    private String outcome;
    private String evidencePath;
    private LocalDateTime createdAt;
}
