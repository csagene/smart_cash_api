package mz.co.bancosmart.identity.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI identityOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Banco Smart — Smart Auth (SCVD & Support Agents) API")
                        .version("1.0.0 (2026-12-16)")
                        .description("Integração oficial SCVD (OAuth2, FAE, Biometria Facial remota e Fixações SCVD) + Gestão de Agentes de Suporte (TTL, Device Binding e Revogação).")
                        .contact(new Contact().name("Cipriano Sagene").email("ciprianosagene@gmail.com")))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"))
                .components(new Components().addSecuritySchemes("bearerAuth",
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Token JWT emitido após validação biométrica SCVD ou login de Agente.")));
    }
}
