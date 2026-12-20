package org.example.fashion.requirement.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("requirement_source")
public class RequirementSource {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long requirementId;
    private Long chunkId;
    private String quoteText;
    private LocalDateTime createdAt;
}
