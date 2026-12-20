package org.example.fashion.image.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("image_mapping")
public class ImageMapping {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long batchId;
    private Long imageId;
    private String targetName;
    private String state;
    private String reason;
    private LocalDateTime createdAt;
}
