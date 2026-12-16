package mz.co.bancosmart.approval.config;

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
    public OpenAPI approvalOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Banco Smart — FAE Web Approval & OTP API")
                        .version("1.0.0")
                        .description("Jornada do Link Seguro Web App do FAE: 1.º validação biométrica facial obrigatória via SCVD, "
                                + "apresentação dos pedidos submetidos no SCVD, e 2.º confirmação por código OTP (6 dígitos) para Aprovar ou Rejeitar.")
                        .contact(new Contact().name("Equipa Técnica Banco Smart / KERKO").email("dev@bancosmart.co.mz")))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"))
                .components(new Components().addSecuritySchemes("bearerAuth",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")));
    }
}
