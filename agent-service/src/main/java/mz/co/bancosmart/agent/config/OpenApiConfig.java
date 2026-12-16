package mz.co.bancosmart.agent.config;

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
    public OpenAPI agentOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Banco Smart — Support Agent Management API")
                        .version("1.0.0")
                        .description("Gestão de Agentes de Suporte externos com contrato temporário (TTL), "
                                + "Device Binding (vinculação de dispositivo), login Modo Agente e revogação imediata em 1 clique.")
                        .contact(new Contact().name("Equipa Técnica Banco Smart / KERKO").email("dev@bancosmart.co.mz")))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"))
                .components(new Components().addSecuritySchemes("bearerAuth",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")));
    }
}
