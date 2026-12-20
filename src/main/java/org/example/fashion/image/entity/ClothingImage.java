package org.example.fashion.image.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("clothing_image")
public class ClothingImage {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long batchId;
    private String relativePath;
    private String features;
    private LocalDateTime createdAt;
}
