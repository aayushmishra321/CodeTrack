import { expect, test } from "@playwright/test";
import { expectAccessible } from "./helpers";

test.describe("study library (system design notes)", () => {
  test("lists all chapters, searches, opens one with its diagrams, and remembers what was read", async ({ page }) => {
    await page.goto("/library");
    await expect(page.getByRole("heading", { name: "Study Library" })).toBeVisible();
    await expect(page.locator("main li a[href^='/library/']")).toHaveCount(28);
    await page.getByLabel("Search chapters").fill("consistent");
    await expect(page.locator("main li a[href^='/library/']")).toHaveCount(1);
    await expectAccessible(page, "library index");
    await page.locator("main li a[href^='/library/']").click();
    await expect(page).toHaveURL(/\/library\/05-consistent-hashing/);
    await expect(page.getByRole("heading", { level: 1 })).toContainText("Consistent Hashing");
    const img = page.locator("article img").first();
    await img.scrollIntoViewIfNeeded();
    await expect.poll(() => img.evaluate((e: HTMLImageElement) => e.complete && e.naturalWidth > 0)).toBe(true);
    await expectAccessible(page, "library chapter");
    await page.getByRole("button", { name: "Mark as read" }).click();
    await page.goto("/library");
    await expect(page.getByText("1 of 28 chapters read")).toBeVisible();
  });
  test("every chapter renders and has working images", async ({ request }) => {
    const index = await (await request.get("/library")).text();
    const slugs = [...new Set([...index.matchAll(/href="\/library\/(\d{2}-[a-z0-9-]+)"/g)].map((m) => m[1]))];
    expect(slugs).toHaveLength(28);
    for (const s of slugs) {
      const res = await request.get(`/library/${s}`);
      expect(res.status(), s).toBe(200);
      for (const m of (await res.text()).matchAll(/src="(\/notes\/system-design\/[^"]+)"/g)) {
        expect((await request.get(m[1])).status(), `${s} ${m[1]}`).toBe(200);
      }
    }
  });
  test("unknown chapters are a 404", async ({ request }) => {
    expect((await request.get("/library/99-nope")).status()).toBe(404);
  });
});
