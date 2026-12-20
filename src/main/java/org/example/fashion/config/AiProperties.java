package org.example.fashion.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Component
@ConfigurationProperties("fashion.ai")
public class AiProperties {
    private String textModel;
    private String visionModel;
    private String embeddingModel;
}
