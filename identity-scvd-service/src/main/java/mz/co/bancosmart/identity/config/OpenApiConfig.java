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
                        .title("Banco Smart — Identity & SCVD Gateway API")
                        .version("1.0.0")
                        .description("Integração oficial com o SCVD (CEDSIF, IP): OAuth2, consulta de FAE pelo NUIT, "
                                + "validação biométrica facial remota (multipart/form-data) e gestão de pedidos de fixação no SCVD.")
                        .contact(new Contact().name("Equipa Técnica Banco Smart / KERKO").email("dev@bancosmart.co.mz")))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"))
                .components(new Components().addSecuritySchemes("bearerAuth",
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Token JWT emitido após validação biométrica SCVD ou login de Agente.")));
    }
}
