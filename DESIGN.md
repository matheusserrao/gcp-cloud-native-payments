# Design brief

## Product
GCP Payment Lab: one page that shows a simulated payment crossing a Google Cloud architecture. One main action: Run.

## Audience and voice
Technical interview reviewers with a few minutes. Plain, direct English. No marketing language.

## Mood
Technical and dark, calm, precise. The diagram is the protagonist.

## Brand
| Token | Value | Use |
|---|---|---|
| `--bg` | `#0B1220` | Page |
| `--surface` | `#131C2E` | Nodes, controls |
| `--line` | `#2C3A54` | Borders, idle edges |
| `--text` / `--muted` | `#E6EDF7` / `#9FB0CA` | Text |
| `--info` | `#6CA8FF` | Message in flight, primary action |
| `--ok` | `#4ADE9A` | Success |
| `--warn` | `#F5B84B` | Retry, duplicate |
| `--bad` | `#FF7A7A` | Failure |

System sans for text; system monospace for events and technical names. Spacing in steps of 4px. Radius 8px.

Only the message and the active service move. With reduced motion, steps appear without travel.

## References
- Linear. Take: calm dark surfaces, precise contrast and spacing. Avoid: marketing gradients and glows.

## Constraints
- State is always written in text, never colour alone. Full keyboard use. Touch targets of at least 44px.
- Vertical diagram on phones. No external fonts or requests, except the closing reaction GIF.
- Never: Google logos, gradients, neon glow, invented metrics, dashboards, decorative cards, side navigation.
- Simulated timing is always labelled as illustrative.

## Decisions log
- 2026-12-17: "Technical dark" chosen over light diagram and blueprint. Palette, type and motion approved by the owner.
- 2026-12-17: Live mode left out for now.
- 2026-12-17: Owner added a random reaction GIF from GIPHY when a scenario ends. It is hidden with reduced motion.

## Open questions
- None.
