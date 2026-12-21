import { defineConfig } from "@playwright/test";

export const checkinUrl = "http://127.0.0.1:3002";
export const checkinServer = {
  // Keep production files and traffic isolated while task dev uses port 3001.
  command: [
    "corepack pnpm --filter checkin build",
    "cd ../apps/checkin",
    "cp -R public .next-e2e/standalone/apps/checkin/",
    "cp -R .next-e2e/static .next-e2e/standalone/apps/checkin/.next-e2e/",
    "HOSTNAME=127.0.0.1 PORT=3002 node .next-e2e/standalone/apps/checkin/server.js",
  ].join(" && "),
  env: { LOCAL_API_PROXY: "true", CHECKIN_DIST_DIR: ".next-e2e" },
  url: `${checkinUrl}/login`,
  timeout: 120_000,
};

export default defineConfig({
  testDir: ".",
  testIgnore: "visual/**",
  outputDir: "../test-results/e2e",
  reporter: [["list"], ["html", { outputFolder: "../playwright-report", open: "never" }]],
  workers: 1,
  webServer: checkinServer,
  timeout: 90_000,
  expect: { timeout: 15_000 },
  use: {
    baseURL: "http://127.0.0.1:3000",
    video: "retain-on-failure",
    trace: "retain-on-failure",
  },
});
