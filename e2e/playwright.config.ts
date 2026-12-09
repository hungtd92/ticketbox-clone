import { defineConfig } from "@playwright/test";

export const checkinUrl = "http://127.0.0.1:3002";
export const checkinServer = {
  // Keep production files and traffic isolated while task dev uses port 3001.
  command: "corepack pnpm --filter checkin build && corepack pnpm --filter checkin start --hostname 127.0.0.1 --port 3002",
  env: { CHECKIN_DIST_DIR: ".next-e2e" },
  url: `${checkinUrl}/login`,
  timeout: 120_000,
};

export default defineConfig({
  testDir: ".",
  testIgnore: "visual/**",
  outputDir: "../test-results/e2e",
  workers: 1,
  webServer: checkinServer,
  timeout: 90_000,
  expect: { timeout: 15_000 },
  use: {
    baseURL: "http://127.0.0.1:3000",
    trace: "retain-on-failure",
  },
});
