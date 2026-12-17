import { NgTemplateOutlet } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, computed, effect, inject, signal, viewChild } from '@angular/core';
import { EdgeId, NARROW, NODES, NodeId, NodeInfo, Point, WIDE, along } from './architecture';
import { durationOf, frameAt } from './engine';
import { pickReaction } from './reactions';
import { SCENARIOS, Scenario } from './scenarios';

function mediaQuery(query: string) {
  const list = window.matchMedia(query);
  const matches = signal(list.matches);
  const update = () => matches.set(list.matches);
  list.addEventListener('change', update);
  inject(DestroyRef).onDestroy(() => list.removeEventListener('change', update));
  return matches.asReadonly();
}

@Component({
  selector: 'app-root',
  imports: [NgTemplateOutlet],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './app.html',
  styleUrl: './app.css',
})
export class App {
  protected readonly scenarios = SCENARIOS;
  protected readonly nodes = NODES;
  protected readonly repository = 'https://github.com/matheusserrao/gcp-cloud-native-payments';

  protected readonly scenario = signal<Scenario>(SCENARIOS[0]);
  protected readonly elapsed = signal(0);
  protected readonly playing = signal(false);
  protected readonly selected = signal<NodeInfo | null>(null);

  /** Chosen on Run so it can load before the scenario ends. */
  protected readonly reaction = signal<string | null>(null);

  protected readonly narrow = mediaQuery('(max-width: 700px)');
  private readonly reducedMotion = mediaQuery('(prefers-reduced-motion: reduce)');
  private readonly log = viewChild<ElementRef<HTMLElement>>('log');

  protected readonly frame = computed(() => frameAt(this.scenario(), this.elapsed()));
  /** Service shown in the panel: the one the visitor picked, otherwise the one that acted last. */
  protected readonly shown = computed(() => {
    if (this.selected() || this.frame().done) return this.selected();
    const last = this.frame().events.at(-1);
    return last ? NODES.find((n) => n.id === last.node)! : null;
  });
  protected readonly layout = computed(() => (this.narrow() ? NARROW : WIDE));
  protected readonly edges = computed(() => {
    const active = this.frame().message;
    return (Object.entries(this.layout().edges) as [EdgeId, readonly Point[]][]).map(([id, points]) => ({
      id,
      points: points.map((p) => p.join(',')).join(' '),
      tone: active?.edge === id ? active.tone : null,
    }));
  });
  protected readonly dot = computed(() => {
    const message = this.frame().message;
    if (!message || this.reducedMotion()) return null;
    const [x, y] = along(this.layout().edges[message.edge], message.progress);
    return { x, y, tone: message.tone };
  });
  protected readonly action = computed(() => {
    if (this.playing()) return 'Pause';
    if (this.frame().done) return 'Replay';
    return this.elapsed() > 0 ? 'Resume' : 'Run';
  });

  private request = 0;

  constructor() {
    inject(DestroyRef).onDestroy(() => cancelAnimationFrame(this.request));
    effect(() => {
      this.frame().events.length;
      const list = this.log()?.nativeElement;
      if (list) queueMicrotask(() => (list.scrollTop = list.scrollHeight));
    });
  }

  protected choose(scenario: Scenario) {
    this.reset();
    this.scenario.set(scenario);
  }

  protected toggle() {
    if (this.playing()) {
      this.stop();
      return;
    }
    if (this.frame().done) this.elapsed.set(0);
    if (this.elapsed() === 0) {
      this.selected.set(null);
      this.prepareReaction();
    }
    this.playing.set(true);
    let last = performance.now();
    const tick = (now: number) => {
      // A hidden tab stops ticking; the cap makes it resume where it was.
      const next = this.elapsed() + Math.min(100, Math.max(0, now - last));
      last = now;
      const end = durationOf(this.scenario());
      this.elapsed.set(Math.min(end, next));
      if (next >= end) this.playing.set(false);
      else this.request = requestAnimationFrame(tick);
    };
    this.request = requestAnimationFrame(tick);
  }

  protected reset() {
    this.stop();
    this.elapsed.set(0);
  }

  protected select(id: NodeId) {
    this.selected.update((current) => (current?.id === id ? null : NODES.find((n) => n.id === id)!));
  }

  protected seconds(ms: number) {
    return (ms / 1000).toFixed(1).padStart(4, '0') + 's';
  }

  private prepareReaction() {
    if (this.reducedMotion()) {
      this.reaction.set(null);
      return;
    }
    const url = pickReaction(this.scenario().id, this.reaction());
    this.reaction.set(url);
    if (url) {
      const image = new Image();
      image.referrerPolicy = 'no-referrer';
      image.src = url;
    }
  }

  private stop() {
    cancelAnimationFrame(this.request);
    this.playing.set(false);
  }
}
