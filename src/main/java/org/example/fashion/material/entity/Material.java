package org.example.fashion.material.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Getter
@Setter
@TableName("material")
public class Material {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long runId;
    private String code;
    private String revision;
    private String sourceType;
    private String title;
    private String sourceRef;
    private LocalDate sourceDate;
    private String accessScope;
    private String ownerName;
    private String simulationBasis;
    private String rawText;
    private String filePath;
    private String importState;
    private String failureReason;
    private LocalDateTime createdAt;
}
