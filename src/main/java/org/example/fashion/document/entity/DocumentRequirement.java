package org.example.fashion.document.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("document_requirement")
public class DocumentRequirement {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long documentId;
    private Long requirementId;
    private String sectionRef;
    private LocalDateTime createdAt;
}
