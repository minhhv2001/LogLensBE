package com.loglens.config.application;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.GroupedOpenApi;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Collections;

@Configuration
public class OpenApiConfiguration {
    private static final String BEARER = "DeveloperJWT";
    private static final String INGEST_KEY = "LogLensIngestKey";
    private static final String DEVICE_HEADER = "X-Device-Id";

    @Bean
    public OpenAPI logLensOpenApi() {
        return new OpenAPI()
                .info(new Info().title("LogLens API").version("v1")
                        .description("API nhận exception, phân tích AI, sự cố, thống kê và thông báo. "
                                + "Đăng nhập bằng /v1/auth/login, sau đó dán accessToken vào Authorize → DeveloperJWT. "
                                + "Dùng cùng X-Device-Id khi đăng nhập và gọi API. "
                                + "API nhận log dùng Authorize → LogLensIngestKey."))
                .components(new Components()
                        .addSecuritySchemes(BEARER, new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")
                                .description("Nhập accessToken nhận từ API đăng nhập, không thêm tiền tố Bearer."))
                        .addSecuritySchemes(INGEST_KEY, new SecurityScheme()
                                .type(SecurityScheme.Type.APIKEY).in(SecurityScheme.In.HEADER)
                                .name("X-LogLens-Key")
                                .description("Khóa nhận log được cấu hình tại backend; không dùng mật khẩu Dev.")));
    }

    @Bean
    public GroupedOpenApi logLensApi() {
        return GroupedOpenApi.builder().group("loglens-v1")
                .packagesToScan("com.loglens.controller")
                .pathsToMatch("/v1/**").pathsToExclude("/v1/api/**")
                .addOpenApiCustomiser(document -> document.getPaths().forEach((path, item) ->
                        item.readOperations().forEach(operation -> configureOperation(path, operation))))
                .build();
    }

    private void configureOperation(String path, Operation operation) {
        if ("/v1/logs".equals(path)) {
            operation.setSecurity(Collections.singletonList(new SecurityRequirement().addList(INGEST_KEY)));
            return;
        }
        boolean login = "/v1/auth/login".equals(path);
        boolean publicEndpoint = login || "/v1/auth/password/forgot".equals(path)
                || "/v1/auth/password/reset".equals(path) || "/v1/".equals(path) || "/v1/info".equals(path);
        operation.setSecurity(publicEndpoint ? Collections.emptyList()
                : Collections.singletonList(new SecurityRequirement().addList(BEARER)));
        if (login || !publicEndpoint) {
            operation.addParametersItem(new Parameter().name(DEVICE_HEADER).in("header").required(true)
                    .description("Mã client, phải khớp mã đã dùng khi đăng nhập; có thể giữ giá trị mẫu khi dùng Swagger.")
                    .schema(new StringSchema().pattern("[A-Za-z0-9_-]{8,255}")
                            ._default("loglens-swagger-client")));
        }
    }
}
