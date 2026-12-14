import { defineConfig } from '@playwright/test';

const port = Number(process.env['PLAYWRIGHT_PORT'] ?? 4225);
const baseURL = 'http://localhost:' + port;

export default defineConfig({
  testDir: './e2e-live',
  outputDir: './test-results/live',
  workers: 1,
  use: { baseURL, launchOptions: { executablePath: process.env['CHROME_BIN'] || undefined } },
  webServer: {
    command: 'node node_modules/@angular/cli/bin/ng.js serve --host localhost --port ' + port,
    url: baseURL,
    timeout: 120000,
  },
});
