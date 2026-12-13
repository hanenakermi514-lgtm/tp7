package org.example.historiqueservice;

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
                new Server().url("/historique-service").description("Via la passerelle"),
                new Server().url("/").description("Direct")));
    }
}