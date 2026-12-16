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
                        .title("Banco Smart — Multi-Channel Disbursement API")
                        .version("1.0.0")
                        .description("Desembolso célere multi-canal (Conta Banco Smart, NIB Interbancário, M-Pesa, e-Mola, m-Kesh) "
                                + "com Idempotency-Key e bloqueio antifraude de titularidade (NUIT do destinatário obrigatório igual ao NUIT do FAE).")
                        .contact(new Contact().name("Equipa Técnica Banco Smart / KERKO").email("dev@bancosmart.co.mz")))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"))
                .components(new Components().addSecuritySchemes("bearerAuth",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")));
    }
}
