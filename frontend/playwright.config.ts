import { defineConfig, devices } from "@playwright/test";
export default defineConfig({
  testDir: "./e2e",
  workers: 1,
  use: { trace: "retain-on-failure" },
  projects: [
    { name: "desktop", use: { ...devices["Desktop Chrome"] } },
    {
      name: "mobile",
      use: { ...devices["Pixel 7"], defaultBrowserType: "chromium" },
    },
  ],
  webServer: [
    {
      command: "pnpm dev:preview",
      url: "http://127.0.0.1:3101/__dev",
      timeout: 120000,
    },
    {
      command: "pnpm start --hostname 127.0.0.1 --port 3102",
      url: "http://127.0.0.1:3102",
      timeout: 60000,
    },
  ],
});
