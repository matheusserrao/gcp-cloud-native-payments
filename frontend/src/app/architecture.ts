export type NodeId = 'client' | 'api' | 'pubsub' | 'worker' | 'db' | 'dlq';
export type EdgeId = 'client-api' | 'api-db' | 'api-pubsub' | 'pubsub-worker' | 'worker-db' | 'pubsub-dlq';
export type Point = readonly [number, number];

export interface NodeInfo {
  id: NodeId;
  name: string;
  service: string;
  role: string;
  aws?: string;
  azure?: string;
}

export const NODES: readonly NodeInfo[] = [
  { id: 'client', name: 'Client', service: 'HTTPS', role: 'Sends the payment with an Idempotency-Key, so a retry can never create a second payment.' },
  { id: 'api', name: 'Payment API', service: 'Cloud Run', role: 'Validates the request, stores the payment, then publishes the event. It answers before the payment is decided.', aws: 'ECS on Fargate', azure: 'Container Apps' },
  { id: 'pubsub', name: 'Events', service: 'Pub/Sub', role: 'Delivers each event at least once and retries with backoff until the worker confirms it.', aws: 'SNS and SQS', azure: 'Service Bus' },
  { id: 'worker', name: 'Worker', service: 'Cloud Run', role: 'Private service that decides the payment. Only Pub/Sub may call it, with a signed identity token.', aws: 'ECS on Fargate', azure: 'Container Apps' },
  { id: 'db', name: 'Payments', service: 'Firestore', role: 'Source of truth. A transaction lets each payment leave PENDING exactly once.', aws: 'DynamoDB', azure: 'Cosmos DB' },
  { id: 'dlq', name: 'Dead letters', service: 'Pub/Sub', role: 'Keeps events that failed every attempt, so they can be inspected and sent again.', aws: 'SQS dead-letter queue', azure: 'Service Bus dead-letter queue' },
];

export interface Layout {
  width: number;
  height: number;
  nodeWidth: number;
  nodeHeight: number;
  nodes: Record<NodeId, Point>;
  edges: Record<EdgeId, readonly Point[]>;
}

export const WIDE: Layout = {
  width: 960, height: 372, nodeWidth: 156, nodeHeight: 84,
  nodes: { client: [90, 46], api: [340, 46], pubsub: [605, 46], worker: [870, 46], dlq: [605, 186], db: [605, 326] },
  edges: {
    'client-api': [[168, 46], [262, 46]],
    'api-pubsub': [[418, 46], [527, 46]],
    'pubsub-worker': [[683, 46], [792, 46]],
    'pubsub-dlq': [[605, 88], [605, 144]],
    'api-db': [[340, 88], [340, 326], [527, 326]],
    'worker-db': [[870, 88], [870, 326], [683, 326]],
  },
};

export const NARROW: Layout = {
  width: 360, height: 452, nodeWidth: 104, nodeHeight: 72,
  nodes: { client: [180, 38], api: [180, 154], pubsub: [180, 284], worker: [180, 414], db: [56, 284], dlq: [304, 284] },
  edges: {
    'client-api': [[180, 74], [180, 118]],
    'api-pubsub': [[180, 190], [180, 248]],
    'pubsub-worker': [[180, 320], [180, 378]],
    'pubsub-dlq': [[232, 284], [252, 284]],
    'api-db': [[128, 154], [56, 154], [56, 248]],
    'worker-db': [[128, 414], [56, 414], [56, 320]],
  },
};

/** Point at `progress` (0..1) of the way along a polyline. */
export function along(points: readonly Point[], progress: number): Point {
  const lengths = points.slice(1).map((p, i) => Math.hypot(p[0] - points[i][0], p[1] - points[i][1]));
  let left = lengths.reduce((a, b) => a + b, 0) * Math.min(1, Math.max(0, progress));
  for (let i = 0; i < lengths.length; i++) {
    if (left <= lengths[i]) {
      const t = lengths[i] === 0 ? 0 : left / lengths[i];
      const [a, b] = [points[i], points[i + 1]];
      return [a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t];
    }
    left -= lengths[i];
  }
  return points[points.length - 1];
}
