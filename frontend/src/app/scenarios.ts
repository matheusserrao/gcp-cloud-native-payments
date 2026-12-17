import { EdgeId, NodeId } from './architecture';

export type Tone = 'info' | 'ok' | 'warn' | 'bad';

export interface Step {
  /** Node that acts once the message arrives. */
  node: NodeId;
  text: string;
  tone?: Tone;
  /** Edge the message travels before the node acts. */
  edge?: EdgeId;
  reverse?: boolean;
  /** Short state shown inside nodes from this step on. */
  notes?: Partial<Record<NodeId, string>>;
  travel?: number;
  hold?: number;
}

export interface Scenario {
  id: string;
  name: string;
  summary: string;
  steps: readonly Step[];
  outcome: { tone: Tone; title: string; why: string };
}

const accepted: readonly Step[] = [
  { node: 'api', edge: 'client-api', text: 'API receives a payment' },
  { node: 'db', edge: 'api-db', text: 'Firestore stores the payment as PENDING', notes: { db: 'PENDING' } },
  { node: 'pubsub', edge: 'api-pubsub', text: 'API publishes payment.requested' },
  { node: 'client', edge: 'client-api', reverse: true, text: 'Client gets 202 Accepted', notes: { client: '202' } },
];

const completed: readonly Step[] = [
  { node: 'worker', edge: 'pubsub-worker', text: 'Pub/Sub delivers the event to the worker' },
  { node: 'db', edge: 'worker-db', tone: 'ok', text: 'Worker moves the payment to SUCCEEDED', notes: { db: 'SUCCEEDED' } },
];

const failedAttempt = (n: number): Step => ({
  node: 'worker', edge: 'pubsub-worker', tone: n === 5 ? 'bad' : 'warn',
  text: `Attempt ${n} of 5 fails${n === 5 ? '' : ', Pub/Sub will retry'}`,
  notes: { worker: 'error', pubsub: `attempt ${n}/5` },
  travel: n === 1 ? 800 : 500, hold: 500,
});

export const SCENARIOS: readonly Scenario[] = [
  {
    id: 'success',
    name: 'Success',
    summary: 'A payment is accepted, then completed in the background.',
    steps: [...accepted, ...completed],
    outcome: {
      tone: 'ok',
      title: 'Payment succeeded',
      why: 'The client got its answer before the payment was decided. A slow worker never slows down the API.',
    },
  },
  {
    id: 'duplicate',
    name: 'Duplicate',
    summary: 'The client retries and Pub/Sub delivers the same event twice.',
    steps: [
      ...accepted,
      { node: 'api', edge: 'client-api', tone: 'warn', text: 'Client retries with the same Idempotency-Key' },
      { node: 'db', edge: 'api-db', tone: 'warn', text: 'Key already exists, so no new payment is created' },
      { node: 'client', edge: 'client-api', reverse: true, text: 'Client gets the original payment ID' },
      ...completed,
      { node: 'worker', edge: 'pubsub-worker', tone: 'warn', text: 'Pub/Sub delivers the same event again' },
      { node: 'db', edge: 'worker-db', tone: 'ok', text: 'Payment is already final, so nothing changes' },
    ],
    outcome: {
      tone: 'ok',
      title: 'One payment, one result',
      why: 'Pub/Sub delivers at least once, so duplicates are normal. The idempotency key and the Firestore transaction make them harmless.',
    },
  },
  {
    id: 'failure',
    name: 'Failure',
    summary: 'The worker keeps failing until the event is set aside.',
    steps: [
      ...accepted,
      ...[1, 2, 3, 4, 5].map(failedAttempt),
      { node: 'dlq', edge: 'pubsub-dlq', tone: 'bad', text: 'Event moves to the dead-letter topic', notes: { dlq: '1 event' } },
    ],
    outcome: {
      tone: 'bad',
      title: 'Event set aside, payment still PENDING',
      why: 'A technical failure is not a declined payment. The event is kept, so it can be sent again once the worker is fixed.',
    },
  },
];
