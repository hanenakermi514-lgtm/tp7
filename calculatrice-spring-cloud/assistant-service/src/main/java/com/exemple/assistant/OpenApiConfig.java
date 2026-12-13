package com.exemple.assistant;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI openAPI() {
        return new OpenAPI().servers(List.of(
                new Server().url("/assistant-service").description("Via la passerelle"),
                new Server().url("/").description("Direct")));
    }
}