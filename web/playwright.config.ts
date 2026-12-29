import { defineConfig } from "@playwright/test";

export default defineConfig({
  testDir: "./e2e",
  fullyParallel: true,
  reporter: "list",
  // Looping animations (the pulsing Next button) would keep elements from ever being "stable".
  use: { baseURL: "http://localhost:4173", hasTouch: true, contextOptions: { reducedMotion: "reduce" } },
  projects: [
    { name: "1280x800", use: { viewport: { width: 1280, height: 800 } } },
    { name: "960x600", use: { viewport: { width: 960, height: 600 } } },
  ],
  webServer: {
    command: "node scripts/serve.mjs",
    env: { PORT: "4173" },
    url: "http://localhost:4173",
    reuseExistingServer: false,
  },
});
