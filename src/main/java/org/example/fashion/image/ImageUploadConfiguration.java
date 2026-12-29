package org.example.fashion.image;

import jakarta.servlet.MultipartConfigElement;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.servlet.MultipartConfigFactory;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.unit.DataSize;

@Configuration(proxyBeanMethods=false)
public class ImageUploadConfiguration {
    @Bean
    WebServerFactoryCustomizer<TomcatServletWebServerFactory> imageMultipartPartCount(
            @Value("${fashion.image.max-files:200}") int maxFiles,
            @Value("${server.tomcat.max-part-count:0}") int configuredPartCount) {
        return factory -> factory.addConnectorCustomizers(connector -> connector.setMaxPartCount(
                configuredPartCount>0 ? configuredPartCount : maxFiles*2+8));
    }

    @Bean
    @ConditionalOnMissingBean(MultipartConfigElement.class)
    MultipartConfigElement imageMultipartConfig(
            @Value("${spring.servlet.multipart.max-file-size:${fashion.image.max-file-size:20MB}}") DataSize fileSize,
            @Value("${spring.servlet.multipart.max-request-size:${fashion.image.max-request-size:512MB}}") DataSize requestSize) {
        MultipartConfigFactory factory=new MultipartConfigFactory();
        factory.setMaxFileSize(fileSize);
        factory.setMaxRequestSize(requestSize);
        return factory.createMultipartConfig();
    }
}
