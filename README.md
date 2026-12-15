# Banco Smart — Plataforma Digital de Crédito Consignado ao FAE (Microsserviços)

Arquitectura **API-First em Microsserviços** construída em **Java 21 LTS + Spring Boot 3.4 + Spring Cloud Gateway**, 100% alinhada ao Documento de Arquitectura (SAD v1.0) do Banco Smart.

## Mapa de Microsserviços e Portas

| Serviço | Porta | Responsabilidade Principal | Swagger UI |
| :--- | :---: | :--- | :--- |
| `api-gateway` | `8080` | Entrada única (DMZ), roteamento, CORS e controlo de cabeçalhos | — |
| `identity-scvd-service` | `8081` | NUIT + Prova de Vida / Biometria Facial SCVD + Leitura de Rendimento e-SISTAFE | `http://localhost:8081/swagger-ui.html` |
| `agent-service` | `8082` | Gestão de Agentes de Suporte (Contrato Curto TTL, Device Binding, Revogação 1 Clique) | `http://localhost:8082/swagger-ui.html` |
| `credit-orchestrator-service` | `8083` | Simulador Parametrizável, AML/KYC, Fixação MRF, Garantias/Livranças, Top-up/Reestruturação | `http://localhost:8083/swagger-ui.html` |
| `web-approval-otp-service` | `8084` | Link Seguro Web App (1.º Biometria SCVD → Ver Pedido → 2.º Código OTP Aprovar/Rejeitar) | `http://localhost:8084/swagger-ui.html` |
| `disbursement-service` | `8085` | Desembolso Multi-Canal (Conta Smart, NIB Interbancário, M-Pesa, e-Mola, m-Kesh) | `http://localhost:8085/swagger-ui.html` |
| `audit-reporting-service` | `8086` | Trilha de Auditoria Imutável (`SHA-256` Hash Chain), SIEM e Relatórios Operacionais | `http://localhost:8086/swagger-ui.html` |
| `shared-common` | — | Biblioteca partilhada (DTOs, `ApiResponse`, códigos de erro e eventos de domínio) | — |

## Arranque Rápido

### 1. Subir Infraestrutura Local (PostgreSQL 16, Redis 7, RabbitMQ)
```powershell
docker compose up -d
```

### 2. Compilar e Testar Todos os Microsserviços
```powershell
.\mvnw.cmd clean test
```

### 3. Executar um Microsserviço Individualmente
```powershell
.\mvnw.cmd -pl identity-scvd-service spring-boot:run
```

## Rotas Principais via API Gateway (`http://localhost:8080`)
- `/api/v1/identity/**` → `identity-scvd-service`
- `/api/v1/agents/**` → `agent-service`
- `/api/v1/simulations/**` e `/api/v1/credits/**` → `credit-orchestrator-service`
- `/api/v1/web-approval/**` → `web-approval-otp-service`
- `/api/v1/disbursements/**` → `disbursement-service`
- `/api/v1/audit/**` → `audit-reporting-service`
