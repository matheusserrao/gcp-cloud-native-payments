#!/usr/bin/env bash
# End-to-end check against the Compose stack: real push delivery, idempotency and dead-lettering.
set -euo pipefail
api=http://localhost:8080/api/v1/payments
pubsub=http://localhost:8085/v1/projects/demo-payment-lab
run=smoke-$(date +%s)-$RANDOM

fail() { echo "FAIL: $*" >&2; exit 1; }
field() { sed -nE "s/.*\"$1\":\"([^\"]*)\".*/\1/p"; }
submit() { curl -sS "$api" -H 'Content-Type: application/json' -H "Idempotency-Key: $1" \
  -d "{\"merchantReference\":\"ORDER-42\",\"amountMinor\":$2,\"currency\":\"EUR\"}" "${@:3}"; }
wait_status() {
  local status
  for _ in $(seq 30); do
    status=$(curl -fsS "$api/$1" | field status)
    [[ $status == "$2" ]] && return
    sleep 1
  done
  fail "payment $1 is $status, expected $2"
}

for _ in $(seq 60); do curl -fsS http://localhost:8080/actuator/health/readiness >/dev/null 2>&1 && break; sleep 1; done

id=$(submit "$run-a" 2500 | field paymentId); [[ -n $id ]] || fail "no payment id"
wait_status "$id" SUCCEEDED; echo "PASS approved payment reaches SUCCEEDED"

[[ $(submit "$run-a" 2500 | field paymentId) == "$id" ]] || fail "replay returned another payment"
echo "PASS same key returns the same payment"

[[ $(submit "$run-a" 2600 -o /dev/null -w '%{http_code}') == 409 ]] || fail "expected 409"
echo "PASS same key with different content is rejected"

id=$(submit "$run-b" 1099 | field paymentId)
wait_status "$id" DECLINED; echo "PASS amount ending in 99 is DECLINED"

marker=$(printf '{"broken":"%s"}' "$run" | base64 | tr -d '\n')
curl -fsS "$pubsub/topics/payment-requested-v1:publish" -H 'Content-Type: application/json' \
  -d "{\"messages\":[{\"data\":\"$marker\"}]}" >/dev/null
for _ in $(seq 40); do
  if curl -fsS "$pubsub/subscriptions/payment-dlq-inspection-v1:pull" -H 'Content-Type: application/json' \
      -d '{"maxMessages":10,"returnImmediately":true}' | grep -qF "$marker"; then
    echo "PASS invalid event is retried, then dead-lettered"; exit 0
  fi
  sleep 1
done
fail "invalid event did not reach the dead-letter topic"
