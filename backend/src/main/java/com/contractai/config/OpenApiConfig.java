package com.contractai.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI contractIntelligenceOpenApi() {
        final String schemeName = "bearerAuth";
        return new OpenAPI()
                .info(new Info()
                        .title("ClauseGuard — Contract Intelligence & Compliance API")
                        .version("v1.0.0")
                        .description("""
                                Production-oriented Multi-Agent AI platform for contract understanding, deterministic risk detection, \
                                semantic clause comparison, jurisdiction-aware compliance matrices, and guided clause amendments.
                                
                                All endpoints return a uniform `ApiResponse<T>` envelope (`success`, `data`, `message`, `error`, `timestamp`). \
                                Authentication uses short-lived Bearer JWT access tokens paired with `HttpOnly; SameSite=Strict` refresh cookies.
                                """)
                        .contact(new Contact().name("ClauseGuard Engineering"))
                        .license(new License().name("MIT")))
                .servers(List.of(new Server().url("/").description("Default Server")))
                .addSecurityItem(new SecurityRequirement().addList(schemeName))
                .components(new Components()
                        .addSecuritySchemes(schemeName, new SecurityScheme()
                                .name(schemeName)
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Paste JWT access token returned by /api/v1/auth/login or /api/v1/auth/register")));
    }
}
