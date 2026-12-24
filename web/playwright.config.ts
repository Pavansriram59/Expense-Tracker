import { defineConfig } from '@playwright/test';

const port = Number(process.env['PLAYWRIGHT_PORT'] ?? 4210);
const baseURL = 'http://127.0.0.1:' + port;

export default defineConfig({
  testDir: './e2e',
  workers: 1,
  use: {
    baseURL,
    launchOptions: { executablePath: process.env['CHROME_BIN'] || undefined },
  },
  webServer: {
    command: 'node node_modules/@angular/cli/bin/ng.js serve --configuration demo --host 127.0.0.1 --port ' + port,
    url: baseURL,
    timeout: 120000,
  },
});
