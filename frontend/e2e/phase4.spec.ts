import { expect, test, type Page } from "@playwright/test";
import { expectAccessible, register } from "./helpers";

const settle = async (page: Page) => {
  await page.locator("h1").first().waitFor();
  await page.getByText(/Loading/i).waitFor({ state: "detached" }).catch(() => {});
  await page.waitForTimeout(400);
};
const setStatus = async (page: Page, title: string, from: string, to: string) => {
  await page.getByRole("button", { name: new RegExp(`^Status of ${title}: ${from}`) }).first().click();
  await page.getByRole("menuitem", { name: to, exact: true }).click();
};

test.describe("daily challenge and revision", () => {
  test("the daily pick completes when solved, is scheduled for review, and a review moves it forward", async ({ page }) => {
    await register(page);
    await page.goto("/daily");
    await settle(page);
    const link = page.locator('main a[href^="/problems/"]').first();
    const title = (await link.innerText()).trim();
    await expect(page.getByText("not an interview count")).toBeVisible();     // honest framing of the frequency score
    await expect(page.getByText("Completed", { exact: true })).toHaveCount(0);

    await setStatus(page, title, "Not started", "Solved");
    await expect(page.getByText("Completed", { exact: true }).first()).toBeVisible();
    await expect(page.getByText("1 challenge completed in total")).toBeVisible();

    await page.goto("/revision");
    await settle(page);
    await expect(page.getByText("Nothing is due")).toBeVisible();              // first review is 1-3 days away
    await page.getByRole("button", { name: "All scheduled" }).click();
    await expect(page.getByRole("link", { name: title, exact: true })).toBeVisible();
    await expect(page.getByText(/Due .*\d{4}/)).toBeVisible();

    await page.goto("/daily");
    await setStatus(page, title, "Solved", "Needs revision");                  // flagging it makes it due immediately
    await page.goto("/revision");
    await settle(page);
    const group = page.getByRole("group", { name: `Review ${title}` });
    await expect(group).toBeVisible();
    await expect(page.getByText("Due now").nth(1)).toBeVisible();
    await group.getByRole("button", { name: /^Good/ }).click();
    await expect(page.getByText(/Next review in \d+ days?/).first()).toBeVisible();
    await expect(page.getByText("Nothing is due")).toBeVisible();
  });
});

test.describe("study plans", () => {
  test("a plan is built from a company list, tracks real progress, and shows on the overview", async ({ page }) => {
    await register(page);
    await page.goto("/plans");
    await settle(page);
    await expect(page.getByText("No plans yet")).toBeVisible();
    await page.getByRole("button", { name: "Create your first plan" }).click();
    await page.getByLabel("Company").selectOption({ label: "Microsoft" });
    await page.getByLabel("Problems per day").fill("2");
    await page.getByLabel("Or number of days").fill("5");
    await page.getByRole("button", { name: "Create plan" }).click();
    await expect(page).toHaveURL(/\/plans\/\d+/);
    await expect(page.getByRole("heading", { name: "Microsoft plan" })).toBeVisible();
    await expect(page.getByText("0 of 10 done")).toBeVisible();
    await expect(page.getByText(/ranked by relative frequency score/)).toBeVisible();

    const first = page.locator('main li a[href^="/problems/"]').first();
    const title = (await first.innerText()).trim();
    await setStatus(page, title, "Not started", "Solved");
    await expect(page.getByText("1 of 10 done")).toBeVisible();
    await expect(page.getByText("Done", { exact: true }).first()).toBeVisible();

    await page.goto("/plans");
    await expect(page.getByText("1 / 10 done")).toBeVisible();
    await page.goto("/overview");
    await expect(page.getByText("Study plan: due today")).toBeVisible();
    await expect(page.locator('main a[href^="/problems/"]').first()).toBeVisible();
  });
});

test.describe("mock assessments", () => {
  test("a timed attempt is self-reported, labelled as such, and updates progress and history", async ({ page }) => {
    await register(page);
    await page.goto("/mocks");
    await settle(page);
    await expect(page.getByText("No mock assessments yet")).toBeVisible();
    await page.getByRole("button", { name: "New mock" }).click();
    await page.getByLabel("Company").selectOption({ label: "Microsoft" });
    await page.getByLabel("Number of problems").fill("2");
    await page.getByLabel("Duration (minutes)").fill("30");
    await page.getByRole("button", { name: "Create mock" }).click();
    await expect(page.getByRole("button", { name: "Start attempt" })).toBeVisible();
    await page.getByRole("button", { name: "Start attempt" }).click();
    await expect(page).toHaveURL(/\/mocks\/attempts\/\d+/);
    await expect(page.getByRole("timer")).toBeVisible();
    await expect(page.getByRole("timer")).toContainText(/\d\d:\d\d/);

    const first = page.locator('main a[href^="/problems/"]').first();
    const title = (await first.innerText()).trim();
    await page.getByLabel(`Outcome for ${title}`).selectOption("SOLVED");
    await page.getByLabel(`Minutes spent on ${title}`).fill("12");
    await page.getByRole("button", { name: "Submit results" }).click();
    await expect(page.getByText("1 / 2")).toBeVisible();
    await expect(page.getByText("(50%)")).toBeVisible();
    await expect(page.getByText(/not verified/)).toBeVisible();
    await expect(page.getByText("12 min")).toBeVisible();

    await page.goto("/mocks");
    await expect(page.getByText("1 / 2 (50%)")).toBeVisible();
    await page.goto("/submissions");
    await settle(page);
    await expect(page.getByText("Marked solved (self-reported)").first()).toBeVisible();
    await expect(page.getByText("Not verified").first()).toBeVisible();        // nothing is ever shown as verified
    await page.goto("/analytics");
    await settle(page);
    await expect(page.getByText("1 submitted · average score 50")).toBeVisible();
  });
});

test.describe("notes and collections", () => {
  test("notes live on the problem page and in the notes section; collections group problems", async ({ page }) => {
    await register(page);
    await page.goto("/notes?tab=collections");
    await settle(page);
    await expect(page.getByText("No collections yet")).toBeVisible();
    await page.getByLabel("New collection").fill("Redo list");
    await page.getByRole("button", { name: "Create collection" }).click();
    await expect(page.getByRole("link", { name: "Redo list" })).toBeVisible();

    await page.goto("/problems/two-sum");
    await settle(page);
    await page.getByRole("button", { name: "New note" }).click();
    await page.getByLabel("Title").fill("My trick");
    await page.getByLabel("Type").selectOption("PATTERN");
    await page.getByLabel("Text").fill("use a hash map of value to index");
    await page.getByRole("button", { name: "Save note" }).click();
    await expect(page.getByText("use a hash map of value to index")).toBeVisible();
    await page.getByLabel("Collection to add to").selectOption({ label: "Redo list" });
    await page.getByRole("button", { name: "Add", exact: true }).click();
    await expect(page.getByRole("link", { name: "Redo list" })).toBeVisible();

    await page.goto("/notes");
    await settle(page);
    await expect(page.getByRole("heading", { name: "My trick" })).toBeVisible();
    await page.getByLabel("Search notes").fill("hash map");
    await expect(page.getByRole("heading", { name: "My trick" })).toBeVisible();
    await page.getByLabel("Search notes").fill("zzzznotfound");
    await expect(page.getByText("No notes match")).toBeVisible();
    await page.getByLabel("Search notes").fill("");

    await page.goto("/notes?tab=collections");
    await page.getByRole("link", { name: "Redo list" }).click();
    await expect(page.getByRole("link", { name: "Two Sum", exact: true })).toBeVisible();
    page.once("dialog", (d) => d.accept());
    await page.getByRole("button", { name: "Delete collection" }).click();
    await expect(page).toHaveURL(/tab=collections/);
    await expect(page.getByText("No collections yet")).toBeVisible();
  });

  test("another user cannot open someone else's collection", async ({ page, browser }) => {
    await register(page);
    await page.goto("/notes?tab=collections");
    await page.getByLabel("New collection").fill("Private");
    await page.getByRole("button", { name: "Create collection" }).click();
    await page.getByRole("link", { name: "Private" }).click();
    await expect(page).toHaveURL(/\/collections\/\d+/);
    const url = page.url();
    const ctx = await browser.newContext();
    const other = await ctx.newPage();
    await register(other);
    await other.goto(url);
    await expect(other.getByText(/not found/i)).toBeVisible();
    await ctx.close();
  });
});

const PAGES = ["/overview", "/daily", "/revision", "/plans", "/mocks", "/notes", "/notes?tab=collections", "/analytics", "/submissions"];

test.describe("phase 4 accessibility", () => {
  test("new pages pass axe in light and dark, empty and with data", async ({ page }) => {
    test.setTimeout(180_000);
    await register(page);
    for (const [label, on] of [["empty", false], ["with data", true]] as const) {
      if (on) {
        await page.goto("/daily"); await settle(page);
        const title = (await page.locator('main a[href^="/problems/"]').first().innerText()).trim();
        await setStatus(page, title, "Not started", "Solved");
        await page.goto("/problems/two-sum"); await settle(page);
        await page.getByRole("button", { name: "New note" }).click();
        await page.getByLabel("Title").fill("Note"); await page.getByRole("button", { name: "Save note" }).click();
        await page.getByText("No notes on this problem yet").waitFor({ state: "detached" });
      }
      for (const path of PAGES) {
        await page.goto(path); await settle(page);
        await page.emulateMedia({ colorScheme: "light" }); await page.evaluate(() => document.documentElement.classList.remove("dark"));
        await page.waitForTimeout(500);                                          // let colour transitions finish before measuring contrast
        await expectAccessible(page, `${path} ${label} light`);
        await page.evaluate(() => document.documentElement.classList.add("dark"));
        await page.waitForTimeout(500);
        await expectAccessible(page, `${path} ${label} dark`);
        await page.evaluate(() => document.documentElement.classList.remove("dark"));
      }
    }
  });
});

test.describe("phase 4 responsive @mobile", () => {
  test("new pages do not overflow or clip controls on a phone", async ({ page }) => {
    await register(page);
    for (const path of PAGES) {
      await page.goto(path); await settle(page);
      const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
      expect(overflow, `${path} horizontal overflow`).toBeLessThanOrEqual(1);
      const clipped = await page.evaluate(() => [...document.querySelectorAll("main button, main a, main input, main select, main textarea")]
        .filter((el) => {
          const r = el.getBoundingClientRect();
          if (r.width === 0 || r.right <= window.innerWidth + 1) return false;
          for (let p = el.parentElement; p; p = p.parentElement) { const o = getComputedStyle(p).overflowX; if (o === "auto" || o === "scroll") return false; }
          return true;
        }).map((el) => (el.textContent || el.getAttribute("aria-label") || el.tagName).trim().slice(0, 30)));
      expect(clipped, `${path} controls past the right edge`).toEqual([]);
    }
  });
});
