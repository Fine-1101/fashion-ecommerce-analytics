package org.example.fashion.common.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("business_batch")
public class BusinessBatch {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long runId;
    private String batchType;
    private String sourceRef;
    private String outputDir;
    private LocalDateTime createdAt;
}
