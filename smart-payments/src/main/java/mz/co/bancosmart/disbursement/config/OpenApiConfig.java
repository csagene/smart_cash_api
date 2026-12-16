package mz.co.bancosmart.disbursement.config;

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
    public OpenAPI disbursementOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Banco Smart — Smart Payments (Desembolso & Auditoria SHA-256) API")
                        .version("1.0.0 (2026-12-16)")
                        .description("Desembolso multi-canal (Conta Smart, NIB, M-Pesa, e-Mola, m-Kesh) com validação obrigatória de titularidade NUIT + Trilha de Auditoria Imutável SHA-256 (RabbitMQ) e exportação CSV.")
                        .contact(new Contact().name("Cipriano Sagene").email("ciprianosagene@gmail.com")))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"))
                .components(new Components().addSecuritySchemes("bearerAuth",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")));
    }
}
