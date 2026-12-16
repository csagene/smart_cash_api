# Banco Smart — Plataforma Digital de Crédito Consignado ao FAE (API em Microsserviços)

Arquitetura **API-First em Microsserviços** construída em **Java 21 LTS + Spring Boot 3.4.3 + Spring Cloud Gateway + Resilience4j + RabbitMQ + PostgreSQL 16 + Flyway**, alinhada ao fluxo operacional do **Banco Smart** e integrada diretamente aos endpoints oficiais do **SCVD (CEDSIF, IP)**.

- **Repositório GitHub:** `https://github.com/csagene/smart_cash_api`
- **Branch de desenvolvimento:** `develop`
- **Diretório local:** `D:\SMART\banco-smart-api`

---

## 1. Mapa de Microsserviços, Portas e Swagger UI

| Módulo / Serviço | Porta | Base de Dados | Responsabilidade Principal | Documentação Swagger UI |
| :--- | :---: | :--- | :--- | :--- |
| `eureka-server` | `8761` | — | **Service Discovery (Netflix Eureka)**: registo automático de todos os microsserviços e balanceamento `lb://` no API Gateway | `http://localhost:8761` |
| `api-gateway` | `8080` | — | Ponto único de entrada (DMZ), roteamento via Eureka (`lb://`), CORS, validação **JWT** e injeção de `X-Actor-Id` / `X-Actor-Role` | — |
| `identity-scvd-service` | `8081` | — | Integração oficial **SCVD**: OAuth2 (`SCVD-AUTH`), confirmação de Funcionário Público pelo NUIT e validação biométrica facial remota no SCVD | `http://localhost:8081/swagger-ui.html` |
| `agent-service` | `8082` | `agent_db` | Gestão de **Agentes de Suporte** externos (contrato curto TTL, *Device Binding*, revogação em 1 clique, emissão JWT) | `http://localhost:8082/swagger-ui.html` |
| `credit-orchestrator-service` | `8083` | `credit_db` | Simulador com taxas parametrizáveis, submissão de fixação MRF (`Idempotency-Key`), regra de garantia física (`> 750.000 MZN`) e geração de token web | `http://localhost:8083/swagger-ui.html` |
| `web-approval-otp-service` | `8084` | `approval_db` | Jornada do Link Seguro do FAE: **1.º Biometria Facial via SCVD** → visualização do pedido → **2.º Código OTP** para Aprovar/Rejeitar | `http://localhost:8084/swagger-ui.html` |
| `disbursement-service` | `8085` | `disbursement_db` | Desembolso multi-canal (**Conta Banco Smart, NIB, M-Pesa, e-Mola, m-Kesh**) com `Idempotency-Key` e bloqueio de contas de terceiros (titularidade NUIT) | `http://localhost:8085/swagger-ui.html` |
| `audit-reporting-service` | `8086` | `audit_db` | Trilha de auditoria imutável (**SHA-256 Hash Chain**), consumidor RabbitMQ (`bancosmart.audit.queue`), verificação de integridade e exportação CSV | `http://localhost:8086/swagger-ui.html` |
| `shared-common` | — | — | Biblioteca comum (`ApiResponse`, `AuditEventDto`, `SimpleJwtUtil`, `RbacHelper`, `RabbitConstants`, DTOs internos) | — |

---

## 2. Credenciais, Acessos e Variáveis de Ambiente (Desenvolvimento / Docker)

> **Atenção (Produção):** Em ambiente de produção/homologação, todas as senhas, chaves JWT e credenciais SCVD devem ser injetadas via variáveis de ambiente ou cofre de segredos (Vault / Secrets Manager), nunca mantendo os valores de desenvolvimento abaixo.

### 2.1 Infraestrutura (`docker-compose.yml`)

| Componente | URL / Host | Porta | Utilizador (`Username`) | Palavra-passe (`Password`) | Notas |
| :--- | :--- | :---: | :--- | :--- | :--- |
| **PostgreSQL 16** | `localhost` (ou `postgres` no Docker) | `5432` | `bancosmart` | `bancosmart_dev_password` | Cria automaticamente 6 BDs via `infra/postgres/init-databases.sql`: `identity_db`, `agent_db`, `credit_db`, `approval_db`, `disbursement_db`, `audit_db` |
| **RabbitMQ (Broker AMQP)** | `localhost` (ou `rabbitmq` no Docker) | `5672` | `bancosmart` | `bancosmart_dev_password` | Exchange: `bancosmart.events` (Topic) / Fila: `bancosmart.audit.queue` (`audit.#`) |
| **RabbitMQ (Interface Web)** | `http://localhost:15672` | `15672` | `bancosmart` | `bancosmart_dev_password` | **Não requer configuração manual** — o código cria exchange, fila e binding automaticamente ao arrancar |
| **Redis 7** | `localhost` (ou `redis` no Docker) | `6379` | — | — | Cache distribuído com persistência AOF ativada |
| **H2 (Local sem Docker)** | `jdbc:h2:mem:<db>;MODE=PostgreSQL` | Em memória | `sa` | *(vazio)* | Usado automaticamente quando corres localmente sem PostgreSQL |

### 2.2 Integração SCVD (CEDSIF, IP)

| Variável de Ambiente | Valor Padrão (Dev) | Descrição |
| :--- | :--- | :--- |
| `SCVD_MODE` | `real` | `real` chama os endpoints oficiais do SCVD (Auth, Lookup FAE, Biometria); `mock` usa simulador offline |
| `SCVD_FIXATION_MODE` | `mock` | `mock` simula submissão/listagem/aprovação/rejeição de fixações no SCVD até termos os curls oficiais; mudar para `real` quando disponíveis |
| `SCVD_BASE_URL` | `https://scvd-mobile-api.rsig.gov.mz/scvd/services/api/v1.0` | URL base da API do SCVD |
| `SCVD_FIXATION_SUBMIT_PATH` | `/fixationws/fixation/submit` | Caminho configurável no SCVD para submeter pedido de fixação |
| `SCVD_FIXATION_LIST_PATH` | `/fixationws/fixation/by-nuit/{nuit}` | Caminho configurável no SCVD para listar pedidos submetidos de um FAE |
| `SCVD_FIXATION_APPROVE_PATH` | `/fixationws/fixation/{orderId}/approve` | Caminho configurável no SCVD para aprovar pedido de fixação |
| `SCVD_FIXATION_REJECT_PATH` | `/fixationws/fixation/{orderId}/reject` | Caminho configurável no SCVD para rejeitar pedido de fixação |
| `SCVD_BASIC_AUTH` | `c2N2ZC1hcGk6c2N2ZGFwaQ==` | Credencial Base64 (`client_id:client_secret`) para `SCVD-AUTH` |
| `SCVD_USERNAME` | `000000000` | Utilizador OAuth2 (`grant_type=password`) no `SCVD-AUTH` |
| `SCVD_PASSWORD` | `scvd2022` | Password OAuth2 no `SCVD-AUTH` |

### 2.3 Segurança, JWT, RBAC e Comunicação Interna

| Variável de Ambiente | Valor Padrão | Descrição |
| :--- | :--- | :--- |
| `JWT_SECRET` | `BancoSmart-Credit-FAE-2026-SuperSecret-HMAC256-Key!!` | Chave HMAC-SHA256 partilhada entre `api-gateway`, `identity-scvd-service` e `agent-service` |
| `ENFORCE_JWT` | `true` (Gateway) | Ativa validação obrigatória de `Authorization: Bearer <token>` no API Gateway |
| `ENFORCE_RBAC` | `true` (Docker) / `false` (Local) | Ativa verificação de perfis (`ROLE_ADMIN`, `ROLE_SUPPORT_AGENT`, `ROLE_FAE`) nos microsserviços |
| `INTERNAL_SERVICE_KEY` | `BancoSmart-Internal-Service-Key-2026` | Cabeçalho `X-Internal-Key` usado nas chamadas HTTP internas entre microsserviços |
| `RABBITMQ_ENABLED` | `true` (Docker) / `false` (Local) | Ativa publicação/consumo de eventos de auditoria no RabbitMQ |
| `RABBIT_AUTOCONFIG_EXCLUDE` | `""` (Docker) / `RabbitAutoConfiguration` (Local) | Evita tentativas de ligação ao RabbitMQ quando se corre localmente sem Docker |
| `REMOTE_CALLS_ENABLED` | `true` (Docker) / `false` (Local) | Ativa chamadas REST inter-serviços com Resilience4j (`@CircuitBreaker` + `@Retry`) |
| `BANK_INTEGRATION_MODE` | `mock` | `mock` simula GED e AML/KYC do Banco Smart; mudar para `real` com VPN/mTLS |
| `BANK_GED_BASE_URL` | `https://ged.internal.bancosmart.co.mz` | URL do GED interno do Banco Smart para encaminhamento directo de BI, NUIT e Declarações |
| `BANK_AML_BASE_URL` | `https://aml.internal.bancosmart.co.mz` | URL do motor AML/KYC interno do Banco Smart |

---

## 3. Como Iniciar a Aplicação

### Pré-requisitos
- **Java 21 LTS** (verificado com OpenJDK 21 Temurin)
- **Docker Desktop** (para correr toda a stack completa com PostgreSQL + RabbitMQ + Redis)
- **Nota Windows:** não precisas de ter o Maven (`mvn`) instalado globalmente — usa sempre o Maven Wrapper incluído (`.\mvnw.cmd`).

### Opção A — Subir Toda a Stack com Docker Compose (Recomendado)
Sobe **PostgreSQL 16 + Redis 7 + RabbitMQ 3.13 + API Gateway + todos os 6 microsserviços** já interligados com JWT, RBAC, RabbitMQ e SCVD real ativos:

```powershell
cd D:\SMART\banco-smart-api
docker compose up --build
```

- Para correr em segundo plano:
  ```powershell
  docker compose up --build -d
  ```
- Para ver os logs em tempo real:
  ```powershell
  docker compose logs -f api-gateway identity-scvd-service audit-reporting-service
  ```
- Para parar tudo (mantendo os dados das BDs):
  ```powershell
  docker compose down
  ```
- Se quiseres subir em modo **SCVD offline (`mock`)** no Docker:
  ```powershell
  $env:SCVD_MODE="mock"
  docker compose up --build
  ```

### Opção B — Correr Localmente sem Docker (H2 em memória, ideal para desenvolvimento rápido)
Cada microsserviço arranca autonomamente com H2 (modo PostgreSQL) + Flyway, sem precisar de PostgreSQL nem RabbitMQ a correr:

```powershell
cd D:\SMART\banco-smart-api

# Primeiro compila e instala o módulo shared-common no repositório local
.\mvnw.cmd -B -pl shared-common install

# Depois arranca o(s) serviço(s) que desejares (cada um num terminal PowerShell):
.\mvnw.cmd -pl api-gateway spring-boot:run
.\mvnw.cmd -pl identity-scvd-service spring-boot:run
.\mvnw.cmd -pl agent-service spring-boot:run
.\mvnw.cmd -pl credit-orchestrator-service spring-boot:run
.\mvnw.cmd -pl web-approval-otp-service spring-boot:run
.\mvnw.cmd -pl disbursement-service spring-boot:run
.\mvnw.cmd -pl audit-reporting-service spring-boot:run
```

### Opção C — Correr no IntelliJ IDEA ou Eclipse / STS
1. Importar a pasta `D:\SMART\banco-smart-api` como **Existing Maven Project** (o IDE reconhecerá os 8 submódulos automaticamente).
2. Configurar o Project SDK para **Java 21**.
3. Executar a classe `*Application.java` de cada serviço desejado (ex.: `IdentityScvdApplication`, `CreditOrchestratorApplication`, `ApiGatewayApplication`).

### Opção D — Executar Todos os Testes Automatizados (9 Módulos)
```powershell
cd D:\SMART\banco-smart-api
.\mvnw.cmd -B clean test
```
Resultado esperado: **`BUILD SUCCESS`** em todos os 9 módulos (incluindo testes do cliente SCVD real, Agentes TTL/Device Binding, Simulador/Fixação, Web Approval/OTP, Desembolso com validação de titularidade NUIT e Trilha SHA-256).

---

## 4. Fluxo Operacional e Exemplos de Chamadas (API Gateway `http://localhost:8080`)

### Rotas Públicas vs. Protegidas por JWT no API Gateway
- **Públicas (sem Bearer Token):**
  - `GET /api/v1/identity/fae/{nuit}`
  - `POST /api/v1/identity/verify-biometrics` e `/api/v1/identity/verify-biometrics/base64`
  - `POST /api/v1/agents/login`
  - `/api/v1/web-approval/**` (autenticação própria via Link Token + Biometria SCVD + OTP)
  - `/actuator/**`, `/swagger-ui/**`, `/v3/api-docs/**`
- **Protegidas (exigem `Authorization: Bearer <JWT>`):**
  - Todas as restantes rotas (`/api/v1/agents`, `/api/v1/simulations/**`, `/api/v1/credits/**`, `/api/v1/disbursements/**`, `/api/v1/audit/**`).

### Passo 1 — Confirmar que o Cidadão é Funcionário Público (SCVD)
O `identity-scvd-service` obtém automaticamente o token no `SCVD-AUTH` (`/authws/oauth/token`) e consulta `/pews/sngrhpublicemployee/findPublicEmployeeDetailsAssignmentByNuit/{nuit}`:

```bash
curl -X GET "http://localhost:8080/api/v1/identity/fae/100379120"
```

### Passo 2 — Validação Biométrica Facial (100% no SCVD) + Emissão de JWT FAE
Envia a foto (`File`) + `nuit`. O serviço reencaminha em `multipart/form-data` (`File` + `Document={"code":"<nuit>","type":{"code":"NUIT"}}`) para `/biometricws/biometric/validate-document` no SCVD e devolve `sessionJwt`:

```bash
curl -X POST "http://localhost:8080/api/v1/identity/verify-biometrics" \
  -F "nuit=123005126" \
  -F "File=@/caminho/para/selfie.jpg"
```

*(Alternativa JSON Base64: `POST /api/v1/identity/verify-biometrics/base64` com `{"nuit":"123005126","facialImageBase64":"..."}`.)*

### Passo 3 — Simulação de Crédito Parametrizada
```bash
curl -X POST "http://localhost:8080/api/v1/simulations" \
  -H "Authorization: Bearer <JWT_FAE_OU_AGENTE>" \
  -H "Content-Type: application/json" \
  -d '{
    "requestedAmountMzn": 250000.00,
    "termMonths": 36,
    "availableMarginMzn": 14025.00,
    "operationType": "NEW_LOAN"
  }'
```

### Passo 4 — Submeter Pedido de Fixação (Gera Link Web para o FAE)
```bash
curl -X POST "http://localhost:8080/api/v1/credits" \
  -H "Authorization: Bearer <JWT_FAE_OU_AGENTE>" \
  -H "Idempotency-Key: CRED-2026-0001" \
  -H "Content-Type: application/json" \
  -d '{
    "nuit": "100379120",
    "requestedAmountMzn": 250000.00,
    "termMonths": 36,
    "disbursementChannel": "MPESA",
    "destinationAccountOrPhone": "841234567",
    "operationType": "NEW_LOAN",
    "agentCode": "AGT-001"
  }'
```
*(Devolve `applicationId` e `webApprovalToken`, e cria automaticamente a sessão no `web-approval-otp-service`.)*

### Passo 5 — Aprovação Expressa do FAE no Link Seguro (Biometria SCVD → OTP)
1. **Validar biometria facial ao abrir o link:**
   ```bash
   curl -X POST "http://localhost:8080/api/v1/web-approval/<webApprovalToken>/verify-biometrics" \
     -H "Content-Type: application/json" \
     -d '{"facialImageBase64":"<BASE64_FOTO>","livenessPassed":true,"faeNuit":"100379120"}'
   ```
2. **Solicitar código OTP (Aprovar ou Rejeitar):**
   ```bash
   curl -X POST "http://localhost:8080/api/v1/web-approval/<webApprovalToken>/request-otp" \
     -H "Content-Type: application/json" \
     -d '{"decision":"APPROVE"}'
   ```
3. **Confirmar OTP (notifica automaticamente o `credit-orchestrator-service`):**
   ```bash
   curl -X POST "http://localhost:8080/api/v1/web-approval/<webApprovalToken>/confirm-otp" \
     -H "Content-Type: application/json" \
     -d '{"otpCode":"123456"}'
   ```

### Passo 6 — Desembolso Multi-Canal (Validação Obrigatória de Titularidade NUIT)
Canais suportados: `CONTA_BANCO_SMART`, `NIB_INTERBANCARIO`, `MPESA`, `EMOLA`, `MKESH`.
```bash
curl -X POST "http://localhost:8080/api/v1/disbursements" \
  -H "Authorization: Bearer <JWT_ADMIN>" \
  -H "Idempotency-Key: DSB-2026-0001" \
  -H "Content-Type: application/json" \
  -d '{
    "applicationId": "BS-2026-XXXXXX",
    "faeNuit": "100379120",
    "destinationHolderNuit": "100379120",
    "amountMzn": 250000.00,
    "channel": "MPESA",
    "destinationReference": "841234567"
  }'
```
*(Se `destinationHolderNuit` for diferente de `faeNuit`, o desembolso é bloqueado com HTTP `403 Forbidden` e registado na auditoria.)*

### Passo 7 — Monitorização da Auditoria Imutável (SHA-256) e RabbitMQ
- **Consultar logs:** `GET http://localhost:8080/api/v1/audit/logs` (requer `ROLE_ADMIN`)
- **Verificar integridade criptográfica:** `GET http://localhost:8080/api/v1/audit/verify-integrity`
- **Exportar CSV:** `GET http://localhost:8080/api/v1/audit/export/csv`
- **Monitorizar fila RabbitMQ:** abrir `http://localhost:15672` (`bancosmart` / `bancosmart_dev_password`) → aba **Queues and Streams** → `bancosmart.audit.queue`.

---

## 5. Resolução Rápida de Problemas (Troubleshooting)

| Sintoma | Causa Provável | Solução |
| :--- | :--- | :--- |
| `'mvn' is not recognized` no Windows | Maven não está no PATH global | Usar `.\mvnw.cmd` dentro de `D:\SMART\banco-smart-api` |
| `401 Unauthorized` ao chamar rotas pelo Gateway (`8080`) | `ENFORCE_JWT=true` ativo sem token Bearer | Enviar `Authorization: Bearer <token>` obtido em `/api/v1/identity/verify-biometrics` ou `/api/v1/agents/login` (ou definir `ENFORCE_JWT=false` em dev) |
| `403 Forbidden` em endpoints de administração | `ENFORCE_RBAC=true` com perfil sem permissão | Usar token com `ROLE_ADMIN` ou cabeçalho `X-Internal-Key` para chamadas internas |
| Erro de ligação ao SCVD em ambiente sem VPN/internet | `SCVD_MODE=real` sem acesso a `scvd-mobile-api.rsig.gov.mz` | Definir `SCVD_MODE=mock` para testar localmente offline |
| Erro `Could not find artifact shared-common` ao correr só 1 módulo | `shared-common` ainda não foi instalado no `.m2` local | Executar `.\mvnw.cmd -B -pl shared-common install` ou usar `-am` (ex.: `.\mvnw.cmd -pl agent-service -am test`) |
