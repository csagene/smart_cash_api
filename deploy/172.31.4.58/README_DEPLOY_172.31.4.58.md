# Guia de Deploy — Banco Smart API no Servidor `172.31.4.58`

## 1. Estrutura do Pacote (Configurações 100% Externas)

```text
deploy-banco-smart-172.31.4.58/
├── config/                          <-- Ficheiros editáveis FORA dos JARs (sem recompilar!)
│   ├── .env.172.31.4.58             <-- Variáveis globais (IP, portas, SCVD 172.31.4.239:8085, JWT)
│   ├── smart-discovery.yml
│   ├── smart-gateway.yml
│   ├── smart-auth.yml
│   ├── smart-credit.yml
│   └── smart-payments.yml
├── jars/                            <-- 5 JARs executáveis Spring Boot
├── scripts/
│   ├── start.sh                     <-- Sobe 1 a 1 OU todos; MATA antes qualquer processo na porta!
│   ├── stop.sh                      <-- Pára 1 a 1 OU todos e liberta as portas
│   ├── logs.sh                      <-- Logs em tempo real (1 serviço OU todos)
│   ├── status.sh                    <-- Estado UP/DOWN, PID e portas
│   ├── start-all.sh / stop-all.sh   <-- Atalhos rápidos
│   └── deploy-docker.sh             <-- Deploy completo via Docker Compose (PostgreSQL + RabbitMQ)
├── docker/                          <-- docker-compose.prod.yml montando ./config:/app/config:ro
├── systemd/                         <-- Unidades Linux apontando para config/<servico>.yml
├── docs/                            <-- Manual de Integração Mobile & Web (v2.1)
├── logs/                            <-- Logs de execução
└── run/                             <-- PIDs activos
```

---

## 2. Instalação no Servidor `172.31.4.58`

```bash
scp deploy-banco-smart-172.31.4.58.zip usuario@172.31.4.58:/tmp/
ssh usuario@172.31.4.58
sudo mkdir -p /opt/banco-smart
sudo unzip -o /tmp/deploy-banco-smart-172.31.4.58.zip -d /opt/banco-smart
sudo chmod +x /opt/banco-smart/scripts/*.sh
```

---

## 3. Como Subir 1 a 1, Subir Todos e Ver Logs em Tempo Real

> **Protecção automática de portas:** antes de arrancar cada microsserviço, o `start.sh` pára automaticamente qualquer processo antigo que esteja a ocupar a porta (`8761`, `8081`, `8082`, `8083`, `8080`).

### Subir TODOS de uma vez:
```bash
cd /opt/banco-smart
./scripts/start.sh all
# ou já subindo e abrindo os logs em tempo real:
./scripts/start.sh all -f
```

### Subir 1 a 1 (na ordem recomendada):
```bash
./scripts/start.sh smart-discovery       # Porta 8761 (Eureka)
./scripts/start.sh smart-auth            # Porta 8081 (Auth, Utilizadores Web, Agentes, SCVD/SCAD)
./scripts/start.sh smart-credit          # Porta 8082 (Simulador, Parametrização, GED, Aprovação Banco)
./scripts/start.sh smart-payments        # Porta 8083 (Desembolso & Auditoria)
./scripts/start.sh smart-gateway         # Porta 8080 (API Gateway)

# Subir 1 serviço e já acompanhar o log ao vivo:
./scripts/start.sh smart-auth -f
```

### Ver Logs em Tempo Real:
```bash
./scripts/logs.sh all                    # Todos os microsserviços ao vivo
./scripts/logs.sh smart-auth             # Apenas smart-auth ao vivo
./scripts/logs.sh smart-credit           # Apenas smart-credit ao vivo
./scripts/logs.sh smart-gateway          # Apenas smart-gateway ao vivo
```

### Verificar Estado e Parar:
```bash
./scripts/status.sh                      # Mostra UP/DOWN, PID e portas
./scripts/stop.sh smart-auth             # Pára apenas 1 serviço e liberta a porta
./scripts/stop.sh all                    # Pára todos e liberta todas as portas
```

---

## 4. URLs Finais em `172.31.4.58`

| Serviço | URL |
|---|---|
| **API Gateway (Mobile & Web)** | `http://172.31.4.58:8080` |
| **Eureka Dashboard** | `http://172.31.4.58:8761` |
| **Swagger `smart-auth`** | `http://172.31.4.58:8081/swagger-ui.html` |
| **Swagger `smart-credit`** | `http://172.31.4.58:8082/swagger-ui.html` |
| **Swagger `smart-payments`** | `http://172.31.4.58:8083/swagger-ui.html` |
