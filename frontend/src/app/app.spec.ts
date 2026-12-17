import { WIDE, NARROW, NODES, along } from './architecture';
import { durationOf, frameAt } from './engine';
import { pickReaction } from './reactions';
import { SCENARIOS } from './scenarios';

const byId = (id: string) => SCENARIOS.find((s) => s.id === id)!;

describe('engine', () => {
  it('shows nothing before the start', () => {
    for (const s of SCENARIOS) expect(frameAt(s, 0)).toMatchObject({ message: null, activeNode: null, events: [], done: false });
  });

  it('finishes every scenario with every event, in order', () => {
    for (const s of SCENARIOS) {
      const { events, done } = frameAt(s, durationOf(s));
      expect(done).toBe(true);
      expect(events.map((e) => e.text)).toEqual(s.steps.map((step) => step.text));
      expect(events.map((e) => e.at)).toEqual(events.map((e) => e.at).sort((a, b) => a - b));
    }
  });

  it('moves the message backwards on replies', () => {
    const reply = byId('success');
    const before = durationOf({ ...reply, steps: reply.steps.slice(0, 3) });
    const early = frameAt(reply, before + 100).message!;
    const late = frameAt(reply, before + 700).message!;
    expect(early.edge).toBe('client-api');
    expect(early.progress).toBeGreaterThan(late.progress);
  });

  it('keeps business and technical outcomes apart', () => {
    const notes = (id: string) => frameAt(byId(id), durationOf(byId(id))).notes;
    expect(notes('success').db).toBe('SUCCEEDED');
    expect(notes('duplicate').db).toBe('SUCCEEDED');
    expect(notes('failure')).toMatchObject({ db: 'PENDING', dlq: '1 event', pubsub: 'attempt 5/5' });
  });

  it('is deterministic', () => {
    expect(frameAt(byId('failure'), 4321)).toEqual(frameAt(byId('failure'), 4321));
  });
});

describe('layouts', () => {
  it('keep every node inside the canvas', () => {
    for (const l of [WIDE, NARROW]) {
      for (const { id } of NODES) {
        const [x, y] = l.nodes[id];
        expect(x - l.nodeWidth / 2).toBeGreaterThanOrEqual(0);
        expect(x + l.nodeWidth / 2).toBeLessThanOrEqual(l.width);
        expect(y - l.nodeHeight / 2).toBeGreaterThanOrEqual(0);
        expect(y + l.nodeHeight / 2).toBeLessThanOrEqual(l.height);
      }
    }
  });

  it('interpolate around corners', () => {
    const corner = [[0, 0], [10, 0], [10, 10]] as const;
    expect(along(corner, 0.25)).toEqual([5, 0]);
    expect(along(corner, 0.75)).toEqual([10, 5]);
    expect(along(corner, 1)).toEqual([10, 10]);
  });
});

describe('reactions', () => {
  it('exist for every scenario and never repeat back to back', () => {
    for (const { id } of SCENARIOS) {
      let previous: string | null = null;
      for (let i = 0; i < 50; i++) {
        const next = pickReaction(id, previous);
        expect(next).toMatch(/^https:\/\/media\.giphy\.com\/media\/\w+\/200w\.webp$/);
        expect(next).not.toBe(previous);
        previous = next;
      }
    }
  });
});
