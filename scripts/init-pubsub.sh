#!/usr/bin/env bash
# Creates the local topics and subscriptions, mirroring infrastructure/pubsub.tf. Safe to re-run.
set -euo pipefail
base=http://pubsub:8085/v1/projects/demo-payment-lab
p=projects/demo-payment-lab

put() {
  local code
  code=$(curl -sS -o /tmp/out -w '%{http_code}' -X PUT "$base/$1" -H 'Content-Type: application/json' -d "$2")
  [[ $code == 200 || $code == 409 ]] || { echo "$1 -> $code"; cat /tmp/out; exit 1; }
  echo "$1 ok"
}

put topics/payment-requested-v1 '{}'
put topics/payment-requested-dlq-v1 '{}'
put subscriptions/payment-dlq-inspection-v1 "{\"topic\":\"$p/topics/payment-requested-dlq-v1\"}"
put subscriptions/payment-processor-v1 "{
  \"topic\":\"$p/topics/payment-requested-v1\",
  \"ackDeadlineSeconds\":60,
  \"pushConfig\":{\"pushEndpoint\":\"http://worker:8080/internal/pubsub/payment-requested\"},
  \"retryPolicy\":{\"minimumBackoff\":\"1s\",\"maximumBackoff\":\"5s\"},
  \"deadLetterPolicy\":{\"deadLetterTopic\":\"$p/topics/payment-requested-dlq-v1\",\"maxDeliveryAttempts\":5}
}"
