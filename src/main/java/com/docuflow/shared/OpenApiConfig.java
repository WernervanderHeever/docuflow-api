package com.docuflow.shared;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    public static final String API_KEY_SCHEME = "apiKey";

    @Bean
    OpenAPI docuFlowOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("DocuFlow API")
                        .version("v1")
                        .description("""
                                Turn unstructured documents into structured, validated JSON.

                                **Authentication:** send your API key as `Authorization: Bearer df_live_...`.
                                Create an account with `POST /api/v1/customers/register` to get your first key.

                                **Processing model:** heavy work (OCR, extraction, PDF operations) runs as
                                asynchronous jobs. Submitting returns `202 Accepted` with a job; poll
                                `GET /api/v1/jobs/{id}` and fetch `GET /api/v1/jobs/{id}/result` when it completes.

                                **Errors:** every error is an RFC 9457 problem document with a stable `code`
                                and the request's `correlation_id`.
                                """))
                .components(new Components().addSecuritySchemes(API_KEY_SCHEME,
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer")
                                .bearerFormat("API key").description("Your DocuFlow API key")))
                .addSecurityItem(new SecurityRequirement().addList(API_KEY_SCHEME));
    }
}
