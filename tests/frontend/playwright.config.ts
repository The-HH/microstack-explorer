import { defineConfig, devices } from '@playwright/test';
import { appUrls, startLocalServers } from './e2e/environment';

const frontendDirectory = '../../frontend';

export default defineConfig({
  testDir: './e2e',
  fullyParallel: true,
  forbidOnly: Boolean(process.env.CI),
  retries: process.env.CI ? 1 : 0,
  workers: process.env.CI ? 1 : undefined,
  reporter: process.env.CI ? 'github' : 'list',
  use: {
    baseURL: appUrls.shell,
    trace: 'retain-on-failure',
    ...devices['Desktop Chrome'],
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
  webServer: startLocalServers
    ? [
        {
          command: 'npm run start:shell',
          cwd: frontendDirectory,
          url: appUrls.shell,
          reuseExistingServer: !process.env.CI,
          timeout: 120_000,
        },
        {
          command: 'npm run start:electricity',
          cwd: frontendDirectory,
          url: appUrls.electricity,
          reuseExistingServer: !process.env.CI,
          timeout: 120_000,
        },
        {
          command: 'npm run start:courses',
          cwd: frontendDirectory,
          url: appUrls.courses,
          reuseExistingServer: !process.env.CI,
          timeout: 120_000,
        },
        {
          command: 'npm run start:garfield',
          cwd: frontendDirectory,
          url: appUrls.garfield,
          reuseExistingServer: !process.env.CI,
          timeout: 120_000,
        },
      ]
    : undefined,
});
