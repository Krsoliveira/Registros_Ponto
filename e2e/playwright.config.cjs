const { defineConfig } = require('@playwright/test');

module.exports = defineConfig({
  testDir: '.',
  testMatch: '*.spec.cjs',
  timeout: 30000,
  retries: process.env.CI ? 1 : 0,
  reporter: process.env.CI ? [['list'], ['html', { open: 'never' }]] : 'list',
  use: {
    baseURL: 'http://127.0.0.1:4173',
    browserName: 'chromium',
    serviceWorkers: 'block',
    trace: 'retain-on-failure',
  },
  projects: [
    { name: 'com-csp', use: { viewport: { width: 1440, height: 900 } } },
    // A ausência de CSP neste projeto permite detectar falhas de escape mascaradas pela política.
    { name: 'sem-csp', use: { bypassCSP: true, viewport: { width: 1440, height: 900 } } },
  ],
  webServer: {
    command: 'node servidor.cjs',
    url: 'http://127.0.0.1:4173',
    reuseExistingServer: false,
    timeout: 15000,
  },
});
