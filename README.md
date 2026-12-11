# vehicle-core-service — Serviço Principal da Plataforma de Revenda de Veículos

Serviço principal da API da plataforma de revenda de veículos (Tech Challenge SOAT — Fase 4, trabalho substitutivo).
Implementa o **cadastro e a edição de veículos** e o **webhook** usado pela entidade que processa o pagamento.
Usa o **seu próprio banco PostgreSQL (`core_db`)**, diferente do banco do serviço de vendas.

Listagens e compras de veículos ficam isoladas no microsserviço
[`vehicle-sales-service`](https://github.com/rafaellarosa07/vehicle-sales-service) (banco `sales_db`), com o qual este
serviço se comunica **via HTTP**.

## Arquitetura

```mermaid
flowchart LR
    FE[Frontend] -->|POST/PUT /vehicles| CORE[vehicle-core-service :8080]
    PAY[Entidade de pagamento] -->|POST /webhooks/payments| CORE
    FE -->|GET /vehicles/available, /vehicles/sold<br/>POST /sales| SALES[vehicle-sales-service :8081]
    CORE -->|PUT /internal/vehicles/id<br/>POST /internal/payments/code| SALES
    CORE --- COREDB[(PostgreSQL core_db)]
    SALES --- SALESDB[(PostgreSQL sales_db)]
```

### Fluxo ponta-a-ponta

1. **Cadastro** — `POST /vehicles` (core) grava no `core_db` e envia o veículo ao serviço de vendas
   (`PUT /internal/vehicles/{id}`). Se o serviço de vendas recusar ou estiver fora, a transação local sofre
   **rollback** (os dois bancos ficam consistentes).
2. **Edição** — `PUT /vehicles/{id}` (core) atualiza e propaga. Veículo vendido ou com venda em andamento → `409`.
3. **Listagem** — `GET /vehicles/available` (sales), ordenada por preço crescente.
4. **Compra** — `POST /sales` (sales) com CPF e data da venda: reserva o veículo e devolve o `paymentCode`.
5. **Pagamento** — a entidade de pagamento chama `POST /webhooks/payments` (core) com
   `{ "paymentCode", "status": "PAID" | "CANCELED" }`. O core repassa ao serviço de vendas
   (`POST /internal/payments/{code}`), que efetiva (`SOLD`) ou cancela (veículo volta a `AVAILABLE`) a venda;
   com a resposta, o core atualiza o status do veículo no cadastro e registra a notificação (auditoria).
6. **Vendidos** — `GET /vehicles/sold` (sales), ordenada por preço crescente.

### Endpoints deste serviço

| Método | Rota | Descrição |
|---|---|---|
| POST | `/vehicles` | Cadastra veículo: `{ "brand", "model", "year", "color", "price" }` |
| PUT | `/vehicles/{id}` | Edita os dados do veículo |
| GET | `/vehicles/{id}` | Consulta o veículo (inclui `status`: `AVAILABLE` / `SOLD`) |
| GET | `/vehicles?status=` | Lista o cadastro (uso administrativo) |
| POST | `/webhooks/payments` | Webhook de pagamento (header `X-Webhook-Secret`, se configurado) |

Swagger: `http://localhost:8080/swagger-ui.html` · Health: `/actuator/health`

### Modelagem

- **vehicles**: `id`, `brand`, `model`, `manufacture_year`, `color`, `price`, `status`, timestamps.
- **payment_notifications**: `id`, `payment_code`, `status`, `outcome` (`PROCESSED` / `REJECTED`), `detail`,
  `received_at` — trilha de auditoria de todas as chamadas do webhook.

Limites de responsabilidade: o core é dono do **cadastro**; o serviço de vendas é dono das **vendas** e das
**listagens** (mantém uma projeção do veículo no seu banco). Rotas internas do serviço de vendas são protegidas por
token compartilhado (`X-Internal-Token`) e não são usadas pelo frontend.

### Stack

Java 21 · Spring Boot 3.5 (Web, Data JPA, Validation, Actuator, RestClient) · PostgreSQL 16 · Flyway ·
springdoc-openapi · JUnit 5 + MockMvc + MockRestServiceServer + H2 · JaCoCo (≥ 80%) · Docker · Kubernetes ·
GitHub Actions.

## Como rodar localmente

Clone os dois repositórios lado a lado:

```bash
git clone https://github.com/rafaellarosa07/vehicle-core-service.git
git clone https://github.com/rafaellarosa07/vehicle-sales-service.git
```

**Opção 1 — Docker Compose (solução completa, 2 serviços + 2 bancos):**

```bash
cd vehicle-core-service
docker compose up --build
# core: http://localhost:8080   sales: http://localhost:8081
```

**Opção 2 — Kubernetes local (Docker Desktop com Kubernetes habilitado):**

```bash
docker build -t ghcr.io/rafaellarosa07/vehicle-sales-service:latest ../vehicle-sales-service
docker build -t ghcr.io/rafaellarosa07/vehicle-core-service:latest .
kubectl apply -f k8s/namespace.yaml
kubectl apply -f ../vehicle-sales-service/k8s/
kubectl apply -f k8s/
kubectl -n vehicle-platform get pods,svc
# NodePorts: core http://localhost:30080  sales http://localhost:30081
```

**Opção 3 — sem Docker (H2 em memória):**

```bash
# terminal 1 (vehicle-sales-service)
INTERNAL_API_TOKEN=dev ./mvnw spring-boot:run -Dspring-boot.run.profiles=local
# terminal 2 (vehicle-core-service)
INTERNAL_API_TOKEN=dev ./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

Variáveis de ambiente: `DATABASE_URL`, `DATABASE_USERNAME`, `DATABASE_PASSWORD`, `SALES_SERVICE_URL`,
`INTERNAL_API_TOKEN`, `WEBHOOK_SECRET`, `PORT` (padrão 8080).

## Como testar

**Testes automatizados + cobertura:**

```bash
./mvnw verify
```

Falha o build se a cobertura de linhas ou branches ficar abaixo de **80%**. Relatório em
`target/site/jacoco/index.html`. Cobertura atual: **~99% de linhas e ~96% de branches** (22 testes).

**Teste ponta-a-ponta** (com os dois serviços rodando):

```bash
CORE_URL=http://localhost:8080 SALES_URL=http://localhost:8081 bash scripts/e2e-test.sh
# no Kubernetes local use as portas 30080/30081 e WEBHOOK_SECRET=webhook-secret-change-me
```

O script cadastra 3 veículos, edita um, lista os veículos à venda (ordenados por preço), efetua a compra,
confirma o pagamento via webhook, lista os vendidos, verifica que o veículo vendido não pode ser editado e testa o
fluxo de pagamento cancelado.

**Manual (curl):**

```bash
curl -X POST localhost:8080/vehicles -H 'Content-Type: application/json' \
  -d '{"brand":"Toyota","model":"Corolla","year":2022,"color":"Prata","price":135000}'
curl localhost:8081/vehicles/available
curl -X POST localhost:8081/sales -H 'Content-Type: application/json' \
  -d '{"vehicleId":"<id>","buyerCpf":"529.982.247-25","saleDate":"2026-12-11"}'
curl -X POST localhost:8080/webhooks/payments -H 'Content-Type: application/json' \
  -d '{"paymentCode":"<paymentCode>","status":"PAID"}'
curl localhost:8081/vehicles/sold
```

## CI/CD

Todas as mudanças entram por **Pull Request** na `main` (branch protegida, exige o check de CI).

- **CI** (`.github/workflows/ci.yml`) — em todo PR: build, testes, gate de cobertura ≥ 80%, resumo de cobertura e
  relatório JaCoCo como artefato, validação do build da imagem Docker.
- **CD** (`.github/workflows/cd.yml`) — no **merge na `main`**: reexecuta o CI, publica a imagem no GHCR
  (`ghcr.io/rafaellarosa07/vehicle-core-service:<sha>` e `:latest`), sobe um cluster Kubernetes (kind), faz o deploy
  da **plataforma completa** (serviço de vendas + banco isolado, e os deployments/services deste repositório + banco
  próprio), aguarda o rollout e executa o **teste ponta-a-ponta** (`scripts/e2e-test.sh`) contra o cluster.
  Opcionalmente faz deploy em um cluster externo (variável `DEPLOY_TARGET=cluster` + secret `KUBE_CONFIG`).

Manifests Kubernetes (`k8s/`): `namespace.yaml`, `core-db.yaml` (Secret + StatefulSet + Service do PostgreSQL),
`core-service.yaml` (Secret, ConfigMap, Deployment com probes e Service NodePort).
