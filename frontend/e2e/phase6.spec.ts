import { expect, test } from "@playwright/test";
import AxeBuilder from "@axe-core/playwright";
import { expectAccessible, register } from "./helpers";

// Admin pages need an administrator: start the backend with ADMIN_EMAIL/ADMIN_PASSWORD and export E2E_ADMIN_EMAIL/E2E_ADMIN_PASSWORD; otherwise those tests skip.
const ADMIN_EMAIL = process.env.E2E_ADMIN_EMAIL;
const ADMIN_PASSWORD = process.env.E2E_ADMIN_PASSWORD;

async function darkAxe(page: import("@playwright/test").Page, label: string) {
  await page.evaluate(() => localStorage.setItem("theme", "dark"));
  await page.reload();
  await expect(page.locator("html")).toHaveClass(/dark/);
  const r = await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa"]).analyze();
  expect(r.violations.filter((v) => v.impact === "serious" || v.impact === "critical").map((v) => v.id), `a11y dark: ${label}`).toEqual([]);
  await page.evaluate(() => localStorage.setItem("theme", "light"));
}

test.describe("leaderboard and achievements", () => {
  test("shows level, locked achievements and an opt-in prompt, accessible in both themes", async ({ page }) => {
    await register(page);
    await page.getByRole("navigation", { name: "Main" }).getByRole("link", { name: "Leaderboard" }).click();
    await expect(page.getByRole("heading", { name: "Leaderboard & achievements" })).toBeVisible();
    await expect(page.getByText("0 XP total")).toBeVisible();
    await expect(page.getByText("First verified solve")).toBeVisible();
    await expect(page.getByText("You are not on the leaderboard")).toBeVisible();
    await expect(page.getByRole("navigation", { name: "Main" }).getByText("Soon")).toHaveCount(0);
    await expectAccessible(page, "leaderboard");
    await page.getByRole("button", { name: "All time" }).click();
    await expect(page.getByRole("button", { name: "All time" })).toHaveAttribute("aria-pressed", "true");
    await darkAxe(page, "leaderboard");
  });
});

test.describe("AI mentor", () => {
  test("explains when it is not configured, otherwise accepts a question; always labelled as advisory", async ({ page }) => {
    await register(page);
    await page.goto("/mentor");
    await expect(page.getByRole("heading", { name: "AI Mentor" })).toBeVisible();
    await expect(page.getByText("never a judge result")).toBeVisible();
    const notConfigured = await page.getByText("The AI mentor is not configured on this server.").isVisible();
    if (notConfigured) await expect(page.getByRole("button", { name: "Send" })).toBeDisabled();
    else await expect(page.getByRole("button", { name: "Send" })).toBeEnabled();
    await expectAccessible(page, "mentor");
    await darkAxe(page, "mentor");
  });

  test("the workspace links to the mentor for that problem", async ({ page }) => {
    await register(page);
    await page.goto("/workspace/two-sum");
    await page.getByRole("link", { name: "Ask the mentor" }).click();
    await expect(page).toHaveURL(/\/mentor\?problem=two-sum/);
    await expect(page.getByLabel("Problem")).toHaveValue("two-sum");
    await expect(page.getByLabel("What do you need?")).toHaveValue("HINT");
  });
});

test.describe("admin area", () => {
  test("is hidden from ordinary users", async ({ page }) => {
    await register(page);
    await expect(page.getByRole("navigation", { name: "Main" }).getByRole("link", { name: "Admin" })).toHaveCount(0);
    await page.goto("/admin");
    await expect(page.getByText("Administrators only")).toBeVisible();
  });

  test("administrators see overview, users, audit log, native problems and imports", async ({ page }) => {
    test.skip(!ADMIN_EMAIL || !ADMIN_PASSWORD, "set E2E_ADMIN_EMAIL and E2E_ADMIN_PASSWORD");
    await page.goto("/login");
    await page.getByLabel("Email").fill(ADMIN_EMAIL!);
    await page.getByLabel("Password", { exact: true }).fill(ADMIN_PASSWORD!);
    await page.getByRole("button", { name: "Sign in" }).click();
    await expect(page).toHaveURL(/\/overview/);
    await page.getByRole("navigation", { name: "Main" }).getByRole("link", { name: "Admin" }).click();
    await expect(page.getByRole("heading", { name: "Administration" })).toBeVisible();
    await expect(page.getByText("Code execution (Judge0)")).toBeVisible();
    await expectAccessible(page, "admin overview");

    await page.getByRole("navigation", { name: "Admin sections" }).getByRole("link", { name: "Users" }).click();
    await expect(page.getByRole("table", { name: "Users" })).toBeVisible();
    await page.getByLabel("Search users by email or name").fill(ADMIN_EMAIL!);
    await page.getByRole("button", { name: "Search", exact: true }).click();
    await expect(page.getByText("You", { exact: true })).toBeVisible();   // no self-service actions on your own row
    await expectAccessible(page, "admin users");

    await page.getByRole("navigation", { name: "Admin sections" }).getByRole("link", { name: "Audit log" }).click();
    await expect(page.getByText("Append-only")).toBeVisible();
    await expectAccessible(page, "admin audit");

    await page.getByRole("navigation", { name: "Admin sections" }).getByRole("link", { name: "Native problems" }).click();
    await expect(page.getByRole("link", { name: "Two Sum" })).toBeVisible();
    await expectAccessible(page, "admin practice");

    await page.getByRole("navigation", { name: "Admin sections" }).getByRole("link", { name: "Dataset imports" }).click();
    await expect(page.getByRole("button", { name: "Import changes" })).toBeVisible();
    await expectAccessible(page, "admin imports");
    await darkAxe(page, "admin imports");
  });
});

test.describe("phase 6 responsive @mobile", () => {
  test("leaderboard and mentor fit a phone", async ({ page }) => {
    await register(page);
    for (const path of ["/leaderboard", "/mentor"]) {
      await page.goto(path);
      await page.locator("h1").first().waitFor();
      await page.waitForLoadState("networkidle");
      const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
      expect(overflow, `horizontal overflow on ${path}`).toBeLessThanOrEqual(1);
    }
  });
});
