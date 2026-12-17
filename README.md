# GCP Payment Lab

A small payment flow on Google Cloud that stays correct when requests repeat, messages arrive twice and workers fail. It processes synthetic data only and never moves money.

**[Open the simulator](https://matheusserrao.github.io/gcp-cloud-native-payments/)**

- **Simulator:** an Angular page that animates the flow in the browser. It calls no backend.
- **Backend:** Java 21 and Spring Boot on Cloud Run, with Pub/Sub and Firestore.
- **Infrastructure:** Terraform, least-privilege identities, and keyless deploys from GitHub Actions.

```mermaid
flowchart LR
  C[Client] -->|Idempotency-Key| A[Payment API<br/>Cloud Run]
  A -->|1. store PENDING| F[(Firestore)]
  A -->|2. publish| P[Pub/Sub]
  P -->|push, OIDC| W[Worker<br/>Cloud Run, private]
  W -->|final state, once| F
  P -.->|after about 5 failures| D[Dead-letter topic]
  G[GitHub Actions] -->|Workload Identity Federation| R[Artifact Registry]
  R --> A
  R --> W
```

## Status

| Part | Status |
|---|---|
| Backend, local end-to-end flow, simulator | Tested locally |
| Google Cloud infrastructure | Created with Terraform |
| Application on Cloud Run | Not deployed yet |

## Run it

**Simulator** (Node 24):

```bash
cd frontend && npm ci && npm start     # http://localhost:4200
```

**Backend** (Docker only, no Google account):

```bash
docker compose up -d --build
./scripts/smoke-local.sh               # approval, replay, conflict, decline, dead letter
docker compose down
```

**Tests** (Java 21, Docker, Node 24):

```bash
(cd backend && ./mvnw test)
(cd frontend && npm test && npx playwright install chromium && npm run e2e)
```

## How it stays correct

| Problem | Answer |
|---|---|
| Client sends the request twice | The `Idempotency-Key` returns the original payment. Different content gets a 409. |
| Publishing fails after the payment is stored | The API returns 503. Retrying with the same key publishes the same event. |
| Pub/Sub delivers an event twice | A Firestore transaction lets a payment leave `PENDING` only once. |
| An event cannot be processed | Pub/Sub retries, then moves it to the dead-letter topic. |
| Business decline vs technical failure | `DECLINED` is a result. A failure leaves the payment `PENDING`. |

Amounts are integer minor units. An amount ending in 99 is declined, so both results are easy to show.

## Deploy to Google Cloud

This creates billable resources. Services scale to zero with one instance at most, but free allowances depend on your account. Create a budget alert first; an alert does not cap spending.

1. Enable billing on a dedicated project, then sign in with `gcloud auth application-default login`.
2. Review and apply:
   ```bash
   cd infrastructure
   cp terraform.tfvars.example terraform.tfvars   # set your project and email; Git ignores it
   terraform init
   terraform plan -out demo.tfplan
   terraform apply demo.tfplan
   ```
3. In GitHub, create the `gcp-demo` environment and add the values from `terraform output github_variables` as repository variables.
4. Run the **Deploy to Google Cloud** workflow. It replaces Google's placeholder image. To roll back, run it with an earlier digest.
5. Call the private API:
   ```bash
   gcloud run services proxy payment-api --region us-central1 --port 8080
   ```

Terraform owns the configuration and the workflow owns the image, so neither undoes the other. Terraform state stays on your machine and is ignored by Git.

**Clean up:** `terraform destroy`. The Firestore database is kept on purpose; delete it separately.

## Monitoring

- A dashboard shows requests, latency, the oldest waiting event and dead letters.
- One dead letter triggers an email, because it means a payment is stuck in `PENDING`.

## Security

- Both services are private. No `allUsers` binding exists.
- API, worker, push and deploy use separate identities. Only the push identity can call the worker.
- No service account keys. The GitHub trust accepts only this repository's numeric ID, the `main` branch and the `gcp-demo` environment.
- Firestore IAM does not separate collections, so the API and the worker share data access.

## The same idea on other clouds

Comparable capabilities, not drop-in replacements.

| Capability | Google Cloud | AWS | Azure |
|---|---|---|---|
| Containers | Cloud Run | ECS on Fargate | Container Apps |
| Messaging | Pub/Sub | SNS and SQS | Service Bus |
| Document database | Firestore | DynamoDB | Cosmos DB |
| Keyless CI identity | Workload Identity Federation | IAM OIDC provider | Workload identity federation |

## Decisions

- [Asynchronous processing without an outbox](docs/adr/001-async-without-outbox.md)
- [Cloud Run and Pub/Sub push](docs/adr/002-cloud-run-and-pubsub.md)

Built with AI assistance (Claude Code).
