/** GIPHY ids of the reactions shown when a scenario ends, by scenario id. */
const REACTIONS: Record<string, readonly string[]> = {
  success: [
    'mSp17qypsdDIL4OHLY',
    'sWBzg2D15WwQjHcxbt',
    'ZSC7Padc60Irbs24gd',
    'tIeCLkB8geYtW',
    'ujTVMASREzuRbH6zy5',
    'pUeXcg80cO8I8',
    '5VKbvrjxpVJCM',
    'wrBURfbZmqqXu',
    'cXblnKXr2BQOaYnTni',
    'j0vs5H7Kcz3Pm9LRDa',
  ],
  duplicate: [
    'xUPGcjUQcWclgK94ti',
    'kd9BlRovbPOykLBMqX',
    'ANbD1CCdA3iI8',
    'SBZqmjYWhIndi6O4Gf',
    'H5C8CevNMbpBqNqFjl',
    'NEvPzZ8bd1V4Y',
    '5XELueHTZd3XCaMGbw',
    '13n7XeyIXEIrbG',
  ],
  failure: [
    '3oz8xLlw6GHVfokaNW',
    'HfFccPJv7a9k4',
    'l1J9u3TZfpmeDLkD6',
    'l3q2K5jinAlChoCLS',
    '1n4iuWZFnTeN6qvdpD',
    'BFYLNwlsSNtcc',
    'Ty9Sg8oHghPWg',
    'jOpLbiGmHR9S0',
    'kE85Vr04k9EBjutNcX',
    'BbJdwrOsM7nTa',
  ],
};

// The 200px WebP is up to 50 times smaller than the original GIF.
const urlOf = (id: string) => `https://media.giphy.com/media/${id}/200w.webp`;

/** Random reaction for a scenario, never the same one twice in a row. */
export function pickReaction(scenarioId: string, previous: string | null, random = Math.random): string | null {
  const options = (REACTIONS[scenarioId] ?? []).map(urlOf).filter((url) => url !== previous);
  return options[Math.floor(random() * options.length)] ?? null;
}
