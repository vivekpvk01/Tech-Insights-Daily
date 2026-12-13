package com.commitguard.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI commitGuardOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("CommitGuard API")
                        .version("1.0.0")
                        .description("Intelligent Git Repository Quality & Risk Analyzer. "
                                + "Heuristic risk scores act as explainable review-priority indicators "
                                + "rather than defect-probability predictions.")
                        .contact(new Contact()
                                .name("CommitGuard")
                                .url("https://github.com/vivekpvk01/Tech-Insights-Daily"))
                        .license(new License().name("MIT")));
    }
}
