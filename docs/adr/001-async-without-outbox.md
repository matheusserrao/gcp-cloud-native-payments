# ADR 1: Asynchronous processing without an outbox

**Context.** The API must store a payment in Firestore and publish an event to Pub/Sub. The two cannot be committed together.

**Decision.** Store first, then publish before answering. If publishing fails, return 503 and leave the payment `PENDING`. A retry with the same `Idempotency-Key` finds the payment and publishes the same event again. The worker changes state inside a Firestore transaction, so duplicate events do nothing.

**Alternatives.** A transactional outbox with a recovery job removes the dependency on the client, but adds a collection, a scheduled job and its monitoring.

**Consequences.** If the client gives up after a 503, the payment stays `PENDING`. That is acceptable for a demo. For real payments, or callers that do not retry, use the outbox.
