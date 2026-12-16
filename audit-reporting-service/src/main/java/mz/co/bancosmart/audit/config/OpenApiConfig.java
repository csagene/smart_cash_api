package mz.co.bancosmart.audit.config;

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
    public OpenAPI auditOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Banco Smart — Immutable Audit & Reporting API")
                        .version("1.0.0")
                        .description("Trilha de auditoria imutável encadeada por SHA-256 (append-only), consumo assíncrono via RabbitMQ, "
                                + "verificação criptográfica de integridade e exportação operacional em CSV.")
                        .contact(new Contact().name("Equipa Técnica Banco Smart / KERKO").email("dev@bancosmart.co.mz")))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"))
                .components(new Components().addSecuritySchemes("bearerAuth",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")));
    }
}
