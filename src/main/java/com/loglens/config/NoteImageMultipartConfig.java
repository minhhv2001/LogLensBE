package com.loglens.config;

import javax.servlet.MultipartConfigElement;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.web.servlet.MultipartConfigFactory;
import org.springframework.context.annotation.*;
import org.springframework.util.unit.DataSize;

/** Explicit upload defaults also apply when the private properties file has no multipart settings yet. */
@Configuration
public class NoteImageMultipartConfig {
    @Bean @ConditionalOnMissingBean(MultipartConfigElement.class)
    public MultipartConfigElement noteImageMultipart(
        @Value("${spring.servlet.multipart.max-file-size:5MB}")String fileSize,
        @Value("${spring.servlet.multipart.max-request-size:6MB}")String requestSize,
        @Value("${spring.servlet.multipart.location:}")String location){
        MultipartConfigFactory factory=new MultipartConfigFactory();factory.setMaxFileSize(DataSize.parse(fileSize));factory.setMaxRequestSize(DataSize.parse(requestSize));if(!location.trim().isEmpty())factory.setLocation(location);return factory.createMultipartConfig();
    }
}
