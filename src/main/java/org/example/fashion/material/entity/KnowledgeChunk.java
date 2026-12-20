package org.example.fashion.material.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("knowledge_chunk")
public class KnowledgeChunk {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long materialId;
    private Integer seqNo;
    private String locator;
    private String cleanedText;
    private String metadata;
    private String embedding;
    private String embeddingModel;
    private String indexState;
    private LocalDateTime createdAt;
}
