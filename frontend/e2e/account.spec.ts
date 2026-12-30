import { expect, test } from "@playwright/test";
import { expectAccessible, PASSWORD, register, uniqueEmail } from "./helpers";

test.describe("account and progress", () => {
  test("anonymous visitors are sent to sign in, with a safe return path", async ({ page }) => {
    await page.goto("/overview");
    await expect(page).toHaveURL(/\/login\?next=%2Foverview/);
  });

  test("wrong password shows a generic error", async ({ page }) => {
    await page.goto("/login");
    await page.getByLabel("Email").fill("nobody@example.com");
    await page.getByLabel("Password", { exact: true }).fill("wrong-password-1");
    await page.getByRole("button", { name: "Sign in" }).click();
    await expect(page.locator("#form-error")).toContainText("Invalid email or password");
  });

  test("a solve is visible on every company that lists the problem, survives reload, and feeds the overview", async ({ page }) => {
    await register(page);
    await expect(page.getByText("Nothing tracked yet")).toBeVisible();          // honest empty state for a new user
    await expect(page.getByText("Accuracy")).toBeVisible();
    await expectAccessible(page, "overview empty");

    await page.goto("/companies/google?period=THIRTY_DAYS");
    await page.getByRole("button", { name: /^Status of Two Sum: Not started/ }).click();
    await page.getByRole("menuitem", { name: "Solved" }).click();
    await expect(page.getByRole("button", { name: /^Status of Two Sum: Solved/ })).toBeVisible();

    await page.goto("/companies/amazon");                                        // a different company lists the same problem
    await page.getByLabel("Search problem titles").fill("two sum");
    await expect(page.getByRole("button", { name: /^Status of Two Sum: Solved/ })).toBeVisible();

    await page.reload();                                                         // refresh cookie restores the session
    await expect(page.getByRole("button", { name: /^Status of Two Sum: Solved/ })).toBeVisible();

    await page.goto("/overview");
    await expect(page.getByText("of 3,393 problems")).toBeVisible();
    await expect(page.getByText("1 day", { exact: true }).first()).toBeVisible(); // streak counted from the real activity
    await expect(page.getByRole("link", { name: "Hash Table", exact: true })).toBeVisible();  // topic mastery
    await expectAccessible(page, "overview with data");

    await page.goto("/problems?progress=SOLVED");
    await expect(page.getByRole("link", { name: "Two Sum", exact: true })).toBeVisible();
  });

  test("bookmarks, favourites and bulk actions", async ({ page }) => {
    await register(page);
    await page.goto("/problems");
    await page.getByLabel("Search problem titles").fill("two sum");
    await page.getByRole("button", { name: "Bookmark Two Sum", exact: true }).click();
    await page.goto("/bookmarks");
    await expect(page.getByRole("link", { name: "Two Sum", exact: true })).toBeVisible();

    await page.goto("/problems");
    await page.getByLabel("Search problem titles").fill("add two");
    await page.getByRole("checkbox", { name: "Select Add Two Numbers" }).click();
    await page.getByRole("button", { name: /Mark as/ }).click();
    await page.getByRole("menuitem", { name: "Attempted" }).click();
    await expect(page.getByRole("button", { name: /^Status of Add Two Numbers: Attempted/ })).toBeVisible();

    await page.goto("/companies");
    await page.getByLabel("Search companies").fill("microsoft");
    await page.getByRole("button", { name: "Favourite Microsoft" }).click();
    await page.goto("/overview");
    await expect(page.getByRole("link", { name: "Microsoft", exact: true })).toBeVisible();   // company preparation card
  });

  test("settings persist and sign-out ends the session", async ({ page }) => {
    const email = await register(page);
    await page.goto("/settings");
    await page.getByLabel("Daily goal (problems)").fill("4");
    await page.getByLabel("Interview date").fill("2030-01-15");
    await page.getByRole("button", { name: "Save preferences" }).click();
    await expect(page.getByText("Settings saved")).toBeVisible();
    await page.goto("/overview");
    await expect(page.getByText("0 / 4")).toBeVisible();
    await expect(page.getByText("Jan 15, 2030")).toBeVisible();

    await page.getByRole("button", { name: "Account menu" }).click();
    await page.getByRole("menuitem", { name: "Sign out" }).click();
    await expect(page).toHaveURL(/\/login/);
    await page.goto("/overview");
    await expect(page).toHaveURL(/\/login/);
    await page.goto("/login");
    await page.getByLabel("Email").fill(email);
    await page.getByLabel("Password", { exact: true }).fill(PASSWORD);
    await page.getByRole("button", { name: "Sign in" }).click();
    await expect(page).toHaveURL(/\/overview/);
  });

  test("account deletion", async ({ page }) => {
    const email = uniqueEmail();
    await register(page, email);
    await page.goto("/settings");
    await page.getByRole("button", { name: /Delete my account/ }).click();
    await page.getByLabel("Enter your password to confirm").fill(PASSWORD);
    await page.getByRole("button", { name: "Permanently delete" }).click();
    await expect(page).toHaveURL(/\/login/);
    await page.getByLabel("Email").fill(email);
    await page.getByLabel("Password", { exact: true }).fill(PASSWORD);
    await page.getByRole("button", { name: "Sign in" }).click();
    await expect(page.locator("#form-error")).toContainText("Invalid email or password");
  });
});

test.describe("responsive @mobile", () => {
  test("mobile navigation drawer works and nothing overflows horizontally", async ({ page }) => {
    await page.goto("/companies");
    await page.getByRole("button", { name: "Open navigation" }).click();
    await page.getByRole("link", { name: "DSA Topics", exact: true }).click();
    await expect(page).toHaveURL(/\/topics/);
    for (const path of ["/companies", "/problems", "/companies/google", "/problems/two-sum"]) {
      await page.goto(path);
      await page.locator("h1").first().waitFor(); await page.getByText(/Loading/i).waitFor({ state: "detached" }).catch(() => {}); await page.waitForTimeout(400);
      const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
      expect(overflow, `${path} horizontal overflow`).toBeLessThanOrEqual(1);
      // Controls must not be clipped by an overflow:hidden ancestor either.
      const clipped = await page.evaluate(() => [...document.querySelectorAll("main button, main a, main input, main select")]
        .filter((el) => {
          const r = el.getBoundingClientRect();
          if (r.width === 0 || r.right <= window.innerWidth + 1) return false;
          for (let p = el.parentElement; p; p = p.parentElement) { const o = getComputedStyle(p).overflowX; if (o === "auto" || o === "scroll") return false; } // deliberately scrollable (e.g. tab strip)
          return true;
        })
        .map((el) => (el.textContent || el.getAttribute("aria-label") || el.tagName).trim().slice(0, 30)));
      expect(clipped, `${path} controls past the right edge`).toEqual([]);
    }
  });
});
