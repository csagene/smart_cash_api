package mz.co.bancosmart.credit.config;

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
    public OpenAPI creditOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Banco Smart — Credit Orchestrator, GED & AML/KYC API")
                        .version("1.0.0")
                        .description("Simulador parametrizável de crédito consignado FAE, submissão de pedidos de fixação ao SCVD, "
                                + "triagem obrigatória AML/KYC e encaminhamento documental (BI, NUIT, Declarações) para o GED do Banco Smart.")
                        .contact(new Contact().name("Equipa Técnica Banco Smart / KERKO").email("dev@bancosmart.co.mz")))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"))
                .components(new Components().addSecuritySchemes("bearerAuth",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")));
    }
}
