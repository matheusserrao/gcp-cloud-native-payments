import { defineConfig } from '@playwright/test';

export default defineConfig({
  preserveOutput: 'always',
  testDir: 'e2e',
  timeout: 60_000,
  use: { baseURL: 'http://localhost:4200', viewport: { width: 1280, height: 800 } },
  webServer: { command: 'npm start', url: 'http://localhost:4200', reuseExistingServer: !process.env['CI'], timeout: 120_000 },
});
