import { expect, test } from "@playwright/test";
import { expectAccessible } from "./helpers";

test.describe("catalog (anonymous)", () => {
  test("companies page lists every imported company and is searchable", async ({ page }) => {
    await page.goto("/companies");
    await expect(page.getByText("470 companies, created from the folders")).toBeVisible();
    await page.getByLabel("Search companies").fill("larsen");
    await expect(page.getByRole("link", { name: "Larsen & Toubro", exact: true })).toBeVisible();
    await page.getByLabel("Search companies").fill("lowe");
    await expect(page.getByRole("link", { name: "Lowe's", exact: true })).toBeVisible();
  });

  test("company page shows source time categories as published", async ({ page }) => {
    await page.goto("/companies/google");
    await expect(page.getByRole("heading", { name: "Google" })).toBeVisible();
    await expect(page.getByText("2,289 unique problems")).toBeVisible();
    await expect(page.getByRole("tab", { name: /Last 30 days\s*75/ })).toBeVisible();
    await page.getByRole("tab", { name: /Last 30 days/ }).click();
    await expect(page).toHaveURL(/period=THIRTY_DAYS/);
    await expect(page.getByText("75 of").or(page.getByText("1-25 of 75"))).toBeVisible();
    await expect(page.getByRole("link", { name: "Two Sum", exact: true })).toBeVisible();
  });

  test("a company with empty source files shows an honest empty state", async ({ page }) => {
    await page.goto("/companies/notion");
    await expect(page.getByText("No questions are listed for Notion")).toBeVisible();
  });

  test("unknown company gives a not-found state, not a crash", async ({ page }) => {
    await page.goto("/companies/does-not-exist");
    await expect(page.getByText("Company not found")).toBeVisible();
  });

  test("problem bank filters, URL state and random pick", async ({ page }) => {
    await page.goto("/problems");
    await expect(page.getByText("3,393 unique problems")).toBeVisible();
    await page.getByRole("button", { name: "Hard", exact: true }).click();
    await expect(page).toHaveURL(/difficulty=HARD/);
    await page.getByLabel("Search problem titles").fill("trapping");
    await expect(page.getByRole("link", { name: "Trapping Rain Water", exact: true })).toBeVisible();
    await expect(page).toHaveURL(/q=trapping/);
    await page.reload();                                                    // filters survive a reload
    await expect(page.getByLabel("Search problem titles")).toHaveValue("trapping");
    await page.getByRole("button", { name: "Clear filters" }).click();
    await page.getByRole("button", { name: /Random/ }).click();
    await expect(page).toHaveURL(/\/problems\/[a-z0-9-]+$/);
  });

  test("problem detail lists every company that references it", async ({ page }) => {
    await page.goto("/problems/two-sum");
    await expect(page.getByRole("heading", { name: "Two Sum" })).toBeVisible();
    await expect(page.getByText(/Listed by \d+ companies/)).toBeVisible();
    await expect(page.getByRole("link", { name: "Open on LeetCode", exact: true })).toHaveAttribute("href", "https://leetcode.com/problems/two-sum");
  });

  test("topics page and topic page", async ({ page }) => {
    await page.goto("/topics");
    await page.getByLabel("Filter topics").fill("dynamic");
    await page.getByRole("link", { name: "Dynamic Programming", exact: true }).click();
    await expect(page.getByRole("heading", { name: "Dynamic Programming" })).toBeVisible();
    await expect(page.getByText("Difficulty distribution")).toBeVisible();
  });

  test("command palette searches problems", async ({ page }) => {
    await page.goto("/companies");
    await page.keyboard.press("Control+k");
    await page.getByPlaceholder(/Search problems, companies/).fill("two sum");
    await page.getByRole("option", { name: /^Two Sum/ }).first().click();
    await expect(page).toHaveURL(/\/problems\/two-sum/);
  });

  test("every navigation section is a real link (nothing is left as Soon)", async ({ page }) => {
    await page.goto("/companies");
    await expect(page.locator('[aria-disabled="true"]')).toHaveCount(0);
    for (const name of ["Study Plans", "Coding Workspace", "AI Mentor", "Leaderboard"]) await expect(page.getByRole("link", { name }).first()).toBeVisible();
  });

  for (const [name, path] of [["companies", "/companies"], ["company", "/companies/amazon"], ["problem bank", "/problems"], ["problem", "/problems/two-sum"], ["topics", "/topics"], ["login", "/login"]]) {
    test(`accessibility: ${name} (light and dark)`, async ({ page }) => {
      await page.goto(path);
      await page.locator("h1").first().waitFor(); await page.getByText(/Loading/i).waitFor({ state: "detached" }).catch(() => {}); await page.waitForTimeout(400);
      await expectAccessible(page, `${name} light`);
      await page.emulateMedia({ colorScheme: "dark" });
      await page.evaluate(() => document.documentElement.classList.add("dark"));
      await expectAccessible(page, `${name} dark`);
    });
  }
});
