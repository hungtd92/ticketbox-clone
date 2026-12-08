import { defineConfig } from "@playwright/test";
import base from "../playwright.config";

export default defineConfig({
  ...base,
  testDir: ".",
  testIgnore: [],
  outputDir: "../../test-results/visual",
  timeout: 150_000,
  use: { ...base.use, viewport: { width: 1280, height: 800 }, reducedMotion: "reduce" },
});
