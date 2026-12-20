package org.example.fashion.copywriting.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("copywriting_row")
public class CopywritingRow {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long batchId;
    private Integer rowNo;
    private String originalText;
    private String generatedText;
    private Integer charCount;
    private String countRule;
    private String checkState;
    private String checkNote;
    private String authorizedBy;
    private LocalDateTime authorizedAt;
    private String submitState;
    private String failureReason;
    private LocalDateTime createdAt;
}
