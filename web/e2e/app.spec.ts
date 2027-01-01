import { expect, test, type Page } from "@playwright/test";

/** No page or panel may need horizontal scrolling on the target screen. */
async function expectFits(page: Page) {
  const overflow = await page.evaluate(() => document.documentElement.scrollWidth - innerWidth);
  expect(overflow).toBeLessThanOrEqual(0);
}

const shot = (page: Page, name: string) => page.screenshot({ path: `test-results/screens/${test.info().project.name}-${name}.png` });

const dart = (page: Page, name: string) => page.locator(`.board-side [data-seg][aria-label="${name}"]`).first().dispatchEvent("click");

const errors: string[] = [];
test.beforeEach(({ page }) => {
  errors.length = 0;
  page.on("pageerror", (e) => errors.push(e.message));
  page.on("dialog", (d) => void d.accept());
});
test.afterEach(() => expect(errors).toEqual([]));

async function addPlayers(page: Page, game: string, names: string[]) {
  await page.goto(`/#/setup/${game}`);
  for (const name of names) {
    await page.getByLabel("New player name").fill(name);
    await page.getByRole("button", { name: "Save player" }).click();
  }
}

test("plays a match of 01, keeps it across reload and records stats", async ({ page }) => {
  await page.goto("/");
  await expect(page.locator(".game-card")).toHaveCount(10);
  await expectFits(page);
  await shot(page, "home");

  await addPlayers(page, "x01", ["Alice", "Bob"]);
  await page.getByRole("radio", { name: "301" }).click();
  await expectFits(page);
  await shot(page, "setup");
  await page.getByRole("button", { name: "Start game" }).click();

  for (let i = 0; i < 3; i++) await dart(page, "T20");
  await expect(page.locator(".card").first().locator(".score")).toHaveText("121");
  await shot(page, "x01");
  await page.getByRole("button", { name: "Next player" }).click();
  await page.getByRole("button", { name: "Next player" }).click();
  await page.reload();
  await expect(page.locator(".card").first().locator(".score")).toHaveText("121");

  await dart(page, "T20");
  await dart(page, "T19");
  await expectFits(page);
  await dart(page, "D2");
  await expect(page.getByRole("dialog", { name: "Alice wins!" })).toBeVisible();
  await page.waitForTimeout(600);
  await shot(page, "result");
  await page.getByRole("button", { name: "Done" }).click();

  await page.goto("/#/players");
  await page.getByRole("button", { name: /Alice/ }).click();
  await expect(page.getByText("Best checkout")).toBeVisible();
  await expectFits(page);
  await shot(page, "profile");

  await page.goto("/#/history");
  await expect(page.getByText("Alice beat Bob")).toBeVisible();
  await shot(page, "history");
  await page.goto("/#/settings");
  await expectFits(page);
  await shot(page, "settings");
});

test("plays cricket against the computer", async ({ page }) => {
  await addPlayers(page, "cricket", ["Alice"]);
  await page.getByRole("button", { name: /Pro Bot/ }).last().click();
  await page.getByRole("button", { name: "Start game" }).click();
  await dart(page, "T20");
  await dart(page, "T19");
  await dart(page, "20");
  await expect(page.locator(".marks tbody tr").first().locator(".points")).toHaveText("20");
  await page.getByRole("button", { name: "Next player" }).click();
  await expect(page.locator(".turn .slot.hit")).toHaveCount(3, { timeout: 8000 });
  await expectFits(page);
  await shot(page, "cricket");
});

test("assigns players to shared-progress teams and remembers the setup", async ({ page }) => {
  await addPlayers(page, "x01", ["Alice", "Bob", "Cara"]);
  await page.getByRole("button", { name: "Play as teams" }).click();
  await expect(page.getByRole("button", { name: "Set up teams to continue" })).toBeDisabled();
  await page.getByLabel("Bob team").selectOption("1");
  await expect(page.getByRole("button", { name: "Start game" })).toBeEnabled();
  await expectFits(page);
  await shot(page, "teams-setup");
  await page.getByRole("button", { name: "Start game" }).click();

  await expect(page.locator(".card")).toHaveCount(2);
  await expect(page.locator(".card").first()).toContainText("Team 1");
  await expect(page.locator(".card").first()).toContainText("Alice");
  await expect(page.locator(".card").first()).toContainText("Cara");
  await expect(page.locator(".card").nth(1)).toContainText("Bob");
  await expectFits(page);
  await shot(page, "team-match");

  await dart(page, "T20");
  await page.getByRole("button", { name: "Next player" }).click();
  await page.getByRole("button", { name: "Next player" }).click();
  await expect(page.locator(".card").first().locator(".score")).toHaveText("441");
  await expect(page.locator(".hint")).toHaveText("Cara to throw");

  await page.getByRole("button", { name: "Home" }).click();
  await page.goto("/#/setup/x01");
  await expect(page.getByRole("button", { name: "Teams on" })).toBeVisible();
  await expect(page.getByLabel("Bob team")).toHaveValue("1");
  await expectFits(page);
});

test("shows eight players without scrolling the play screen", async ({ page }) => {
  await page.goto("/#/setup/killer");
  for (let i = 0; i < 8; i++) await page.getByRole("button", { name: "+ Guest" }).click();
  await page.getByRole("button", { name: "Start game" }).click();
  const clipped = await page.locator(".cards").evaluate((e) => e.scrollHeight - e.clientHeight);
  expect(clipped).toBeLessThanOrEqual(1);
  await expect(page.getByRole("button", { name: "Next player" })).toBeInViewport();
  await shot(page, "killer");
});

test("works offline after the first load", async ({ page, context }) => {
  await page.goto("/");
  await page.evaluate(() => navigator.serviceWorker.ready.then(() => undefined));
  await context.setOffline(true);
  await page.reload();
  await expect(page.locator(".game-card")).toHaveCount(10);
});
