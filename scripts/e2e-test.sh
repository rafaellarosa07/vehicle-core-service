#!/usr/bin/env bash
# Teste ponta-a-ponta da plataforma: cadastro -> edição -> listagem -> compra -> webhook de pagamento -> vendidos.
# Mostra os dois serviços segregados (cada um com seu banco) se comunicando via HTTP.
#
# Uso:
#   CORE_URL=http://localhost:8080 SALES_URL=http://localhost:8081 ./scripts/e2e-test.sh
# Variáveis opcionais: WEBHOOK_SECRET (header X-Webhook-Secret, se configurado no core)
set -euo pipefail

CORE_URL="${CORE_URL:-http://localhost:8080}"
SALES_URL="${SALES_URL:-http://localhost:8081}"
WEBHOOK_SECRET="${WEBHOOK_SECRET:-}"

PY=python3
"$PY" -c '' >/dev/null 2>&1 || PY=python

step() { printf '\n\033[1;34m==> %s\033[0m\n' "$*"; }
ok()   { printf '\033[1;32m    ✔ %s\033[0m\n' "$*"; }
fail() { printf '\033[1;31m    ✘ FALHOU: %s\033[0m\n' "$*"; exit 1; }

# Lê um campo do JSON da entrada padrão (ex.: jget paymentCode | jget vehicle.status)
jget() {
  "$PY" -c 'import sys, json
d = json.load(sys.stdin)
for k in sys.argv[1].split("."):
    d = d[int(k)] if isinstance(d, list) else d[k]
print(d)' "$1"
}
# Verifica se uma lista JSON contém um item com o id informado
jhas_id() {
  "$PY" -c 'import sys, json; sys.exit(0 if any(i["id"] == sys.argv[1] for i in json.load(sys.stdin)) else 1)' "$1"
}
# Verifica se a lista está ordenada por preço crescente
jsorted_by_price() {
  "$PY" -c 'import sys, json; p = [float(i["price"]) for i in json.load(sys.stdin)]; sys.exit(0 if p == sorted(p) else 1)'
}
pretty() { "$PY" -c 'import sys, json; print(json.dumps(json.load(sys.stdin), indent=2, ensure_ascii=False))' 2>/dev/null || cat; }

# call EXPECTED_STATUS METHOD URL [BODY] -> imprime a requisição/resposta e devolve o corpo em $BODY
call() {
  local expected=$1 method=$2 url=$3 data=${4:-}
  local args=(-sS -w '\n%{http_code}' -X "$method" "$url" -H 'Content-Type: application/json')
  [[ -n "$WEBHOOK_SECRET" && "$url" == *"/webhooks/"* ]] && args+=(-H "X-Webhook-Secret: $WEBHOOK_SECRET")
  [[ -n "$data" ]] && args+=(-d "$data")
  printf '    \033[0;36m%s %s\033[0m %s\n' "$method" "$url" "$data"
  local out status
  out=$(curl "${args[@]}")
  status=$(tail -n1 <<<"$out")
  BODY=$(sed '$d' <<<"$out")
  printf '    HTTP %s\n' "$status"
  [[ -n "$BODY" ]] && pretty <<<"$BODY" | sed 's/^/      /'
  [[ "$status" == "$expected" ]] || fail "$method $url retornou HTTP $status (esperado $expected)"
}

step "1. Health check dos dois serviços (cada um com seu próprio banco)"
call 200 GET "$CORE_URL/actuator/health";  ok "vehicle-core-service UP"
call 200 GET "$SALES_URL/actuator/health"; ok "vehicle-sales-service UP"

step "2. Cadastro de veículos para venda (serviço principal)"
call 201 POST "$CORE_URL/vehicles" '{"brand":"Toyota","model":"Corolla","year":2022,"color":"Prata","price":135000.00}'
COROLLA=$(jget id <<<"$BODY")
call 201 POST "$CORE_URL/vehicles" '{"brand":"Fiat","model":"Argo","year":2023,"color":"Vermelho","price":78000.00}'
ARGO=$(jget id <<<"$BODY")
call 201 POST "$CORE_URL/vehicles" '{"brand":"Jeep","model":"Compass","year":2024,"color":"Preto","price":189900.00}'
COMPASS=$(jget id <<<"$BODY")
ok "3 veículos cadastrados"

step "3. Edição dos dados do veículo (serviço principal propaga ao serviço de vendas via HTTP)"
call 200 PUT "$CORE_URL/vehicles/$COROLLA" '{"brand":"Toyota","model":"Corolla XEi","year":2022,"color":"Prata","price":129900.00}'
ok "Corolla editado (modelo e preço)"

step "4. Listagem de veículos à venda, ordenada por preço (serviço de vendas)"
call 200 GET "$SALES_URL/vehicles/available"
jhas_id "$COROLLA" <<<"$BODY" && jhas_id "$ARGO" <<<"$BODY" && jhas_id "$COMPASS" <<<"$BODY" || fail "veículos não sincronizados"
jsorted_by_price <<<"$BODY" || fail "listagem não está ordenada por preço"
ok "veículos sincronizados e ordenados do mais barato para o mais caro"

step "5. Venda do Corolla (CPF do comprador e data da venda)"
call 201 POST "$SALES_URL/sales" "{\"vehicleId\":\"$COROLLA\",\"buyerCpf\":\"529.982.247-25\",\"saleDate\":\"$(date +%Y-%m-%d)\"}"
PAYMENT_CODE=$(jget paymentCode <<<"$BODY")
ok "venda registrada como PENDING; código de pagamento: $PAYMENT_CODE"

step "6. Veículo reservado não aparece mais na listagem à venda e não pode ser vendido de novo"
call 200 GET "$SALES_URL/vehicles/available"
! jhas_id "$COROLLA" <<<"$BODY" || fail "veículo reservado ainda aparece à venda"
call 409 POST "$SALES_URL/sales" "{\"vehicleId\":\"$COROLLA\",\"buyerCpf\":\"111.444.777-35\"}"
ok "venda dupla bloqueada"

step "7. Webhook: entidade de pagamento informa que o pagamento foi EFETUADO"
call 200 POST "$CORE_URL/webhooks/payments" "{\"paymentCode\":\"$PAYMENT_CODE\",\"status\":\"PAID\"}"
ok "pagamento confirmado"

step "8. Listagem de veículos vendidos, ordenada por preço (serviço de vendas)"
call 200 GET "$SALES_URL/vehicles/sold"
jhas_id "$COROLLA" <<<"$BODY" || fail "Corolla não aparece como vendido"
jsorted_by_price <<<"$BODY" || fail "listagem não está ordenada por preço"
ok "Corolla aparece como vendido"

step "9. Cadastro principal reflete a venda e bloqueia edição de veículo vendido"
call 200 GET "$CORE_URL/vehicles/$COROLLA"
[[ "$(jget status <<<"$BODY")" == "SOLD" ]] || fail "status no core deveria ser SOLD"
call 409 PUT "$CORE_URL/vehicles/$COROLLA" '{"brand":"Toyota","model":"Corolla","year":2022,"color":"Prata","price":1.00}'
ok "veículo vendido não pode ser editado"

step "10. Fluxo de pagamento CANCELADO: o Argo volta a ficar à venda"
call 201 POST "$SALES_URL/sales" "{\"vehicleId\":\"$ARGO\",\"buyerCpf\":\"111.444.777-35\"}"
CANCEL_CODE=$(jget paymentCode <<<"$BODY")
call 200 POST "$CORE_URL/webhooks/payments" "{\"paymentCode\":\"$CANCEL_CODE\",\"status\":\"CANCELED\"}"
call 200 GET "$SALES_URL/vehicles/available"
jhas_id "$ARGO" <<<"$BODY" || fail "Argo deveria voltar a ficar à venda"
ok "pagamento cancelado e veículo disponível novamente"

printf '\n\033[1;32m✔ Teste ponta-a-ponta concluído com sucesso\033[0m\n'
