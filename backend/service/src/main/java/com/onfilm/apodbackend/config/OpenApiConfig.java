package com.onfilm.apodbackend.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI / Swagger configuration for the APOD Backend API.
 */
@Configuration
public class OpenApiConfig {

    /**
     * Defines OpenAPI metadata displayed in Swagger UI.
     *
     * @return The configured {@link OpenAPI} instance.
     */
    @Bean
    public OpenAPI apodOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("APOD Backend API")
                        .version("v1")
                        .description("REST API for NASA Astronomy Picture of the Day (APOD) records."));
    }
}
