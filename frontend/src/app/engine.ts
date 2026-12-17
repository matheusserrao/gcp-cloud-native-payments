import { EdgeId, NodeId } from './architecture';
import { Scenario, Step, Tone } from './scenarios';

const TRAVEL_MS = 800;
const HOLD_MS = 1200; // long enough to read the service panel

export interface LoggedEvent {
  at: number;
  text: string;
  tone: Tone;
  node: NodeId;
}

export interface Frame {
  /** Message in flight, if any. `progress` already accounts for direction. */
  message: { edge: EdgeId; progress: number; tone: Tone } | null;
  activeNode: NodeId | null;
  activeTone: Tone;
  notes: Partial<Record<NodeId, string>>;
  events: LoggedEvent[];
  done: boolean;
}

const travelOf = (step: Step) => (step.edge ? (step.travel ?? TRAVEL_MS) : 0);
const holdOf = (step: Step) => step.hold ?? HOLD_MS;

export const durationOf = (scenario: Scenario) =>
  scenario.steps.reduce((total, step) => total + travelOf(step) + holdOf(step), 0);

/** The whole picture at a moment in time. Pure, so pause and replay are only a matter of which time is asked for. */
export function frameAt(scenario: Scenario, elapsed: number): Frame {
  const frame: Frame = { message: null, activeNode: null, activeTone: 'info', notes: {}, events: [], done: false };
  let start = 0;
  for (const step of scenario.steps) {
    const tone = step.tone ?? 'info';
    const arrival = start + travelOf(step);
    if (elapsed < arrival) {
      if (elapsed > start && step.edge) {
        const progress = (elapsed - start) / (arrival - start);
        frame.message = { edge: step.edge, progress: step.reverse ? 1 - progress : progress, tone };
        frame.activeNode = null;
      }
      return frame;
    }
    if (elapsed === 0) return frame;
    frame.events.push({ at: arrival, text: step.text, tone, node: step.node });
    frame.notes = { ...frame.notes, ...step.notes };
    frame.activeNode = step.node;
    frame.activeTone = tone;
    start = arrival + holdOf(step);
  }
  frame.done = elapsed >= start;
  return frame;
}
