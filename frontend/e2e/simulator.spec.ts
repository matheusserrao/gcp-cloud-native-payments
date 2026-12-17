import { expect, test } from '@playwright/test';

test.beforeEach(async ({ page }) => {
  const external: string[] = [];
  page.on('request', (r) => {
    if (!['localhost', 'media.giphy.com'].includes(new URL(r.url()).hostname)) external.push(r.url());
  });
  if (!process.env['REAL_GIFS']) {
    const body = '<svg xmlns="http://www.w3.org/2000/svg" width="200" height="160"><rect width="200" height="160" fill="#456"/></svg>';
    await page.route('https://media.giphy.com/**', (route) => route.fulfill({ contentType: 'image/svg+xml', body }));
  }
  await page.goto('/');
  // Every test also proves the page only talks to GIPHY, for the closing reaction.
  (page as any).external = external;
});
test.afterEach(({ page }) => expect((page as any).external).toEqual([]));

for (const [name, outcome, last] of [
  ['Success', 'Payment succeeded', 'Worker moves the payment to SUCCEEDED'],
  ['Duplicate', 'One payment, one result', 'nothing changes'],
  ['Failure', 'payment still PENDING', 'dead-letter topic'],
]) {
  test(`${name} runs to its outcome`, async ({ page }, info) => {
    await page.getByRole('radio', { name }).check({ force: true });
    await page.getByRole('button', { name: 'Run', exact: true }).click();
    await expect(page.getByRole('heading', { name: outcome })).toBeVisible({ timeout: 40_000 });
    await expect(page.getByRole('log').locator('li').last()).toContainText(last);
    await expect(page.getByRole('button', { name: 'Replay' })).toBeVisible();
    const gif = page.getByAltText('Reaction GIF');
    await expect(gif).toBeVisible();
    await expect.poll(() => gif.evaluate((i: HTMLImageElement) => i.naturalWidth)).toBeGreaterThan(0);
    await page.screenshot({ path: info.outputPath('done.png'), fullPage: true });
    await page.getByRole('button', { name: 'Reset' }).click();
    await expect(gif).toHaveCount(0);
  });
}

test('pause freezes, resume continues, switching scenario resets', async ({ page }) => {
  const events = page.getByRole('log').locator('li time');
  await page.getByRole('button', { name: 'Run', exact: true }).click();
  await expect(events).toHaveCount(1);
  await page.getByRole('button', { name: 'Pause' }).click();
  const count = await events.count();
  await page.waitForTimeout(1800);
  expect(await events.count()).toBe(count);
  await page.getByRole('button', { name: 'Resume' }).click();
  await expect(events).toHaveCount(count + 1);
  await page.getByRole('radio', { name: 'Failure' }).check({ force: true });
  await expect(events).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Run', exact: true })).toBeVisible();
});

test('panel follows the active service until the visitor picks one', async ({ page }) => {
  const panel = page.locator('.panel');
  await page.getByRole('button', { name: 'Run', exact: true }).click();
  for (const name of ['Payment API Cloud Run', 'Payments Firestore', 'Events Pub/Sub']) {
    await expect(panel.getByRole('heading', { name })).toBeVisible();
  }
  await expect(panel.getByRole('button', { name: 'Close' })).toHaveCount(0);
  await page.locator('[data-node=dlq]').click();
  await page.waitForTimeout(2500);
  await expect(panel.getByRole('heading', { name: 'Dead letters' })).toBeVisible();
  await panel.getByRole('button', { name: 'Close' }).click();
  await expect(panel.getByRole('heading', { name: 'Dead letters' })).toHaveCount(0);
});

test('works with the keyboard alone', async ({ page }) => {
  await page.getByRole('radio', { name: 'Success' }).focus();
  await page.keyboard.press('ArrowRight');
  await expect(page.getByRole('radio', { name: 'Duplicate' })).toBeChecked();
  await page.keyboard.press('Tab');
  await page.keyboard.press('Enter');
  await expect(page.getByRole('button', { name: 'Pause' })).toBeFocused();
  await page.locator('[data-node=pubsub]').focus();
  await page.keyboard.press('Enter');
  await expect(page.getByRole('heading', { name: 'Events Pub/Sub' })).toBeVisible();
  await expect(page.getByText('Service Bus')).toBeVisible();
});

test('reduced motion keeps the steps and drops the travelling message', async ({ page }) => {
  await page.emulateMedia({ reducedMotion: 'reduce' });
  page.on('request', (r) => expect(r.url()).not.toContain('giphy'));
  await page.getByRole('button', { name: 'Run', exact: true }).click();
  await expect(page.getByRole('log').locator('li time')).toHaveCount(2);
  await expect(page.locator('.dot')).toHaveCount(0);
});

test('fits a phone', async ({ page }, info) => {
  await page.setViewportSize({ width: 375, height: 812 });
  await page.getByRole('button', { name: 'Run', exact: true }).click();
  await expect(page.locator('.dot')).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(375);
  await expect(page.getByRole('log').locator('li time')).toHaveCount(3);
  await expect(page.getByAltText('Reaction GIF')).toBeVisible({ timeout: 40_000 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(375);
  await page.screenshot({ path: info.outputPath('phone.png'), fullPage: true });
});
