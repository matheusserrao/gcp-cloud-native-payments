# ADR 2: Cloud Run and Pub/Sub push

**Context.** Two small stateless services, little traffic, a near-zero budget, and no one to operate a cluster.

**Decision.** Run the API and the worker on Cloud Run from one image, scaling to zero. Pub/Sub pushes events to the private worker with a signed OIDC token.

**Alternatives.**
- GKE gives more control over networking and scheduling, but a cluster costs money and needs care while idle.
- Kafka suits long retention, replay and ordered streams. This flow only needs reliable delivery to one consumer.

**Consequences.**
- The first request after idle is slow while the JVM starts. The 60s acknowledgement deadline keeps that from counting as a failed delivery.
- Delivery is at least once and the five-attempt limit is approximate.
- Pub/Sub push needs a public HTTPS endpoint. Moving the worker into a private GKE cluster would mean switching to a pull subscriber.
