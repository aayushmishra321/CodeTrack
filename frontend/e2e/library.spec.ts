import { expect, test } from "@playwright/test";
import { expectAccessible } from "./helpers";

// The Study Library is static content (no API calls), so these tests only need `next start`.
test.describe("study library", () => {
  test("home lists every subject, searches all notes and opens one", async ({ page }) => {
    await page.goto("/library");
    await expect(page.getByRole("heading", { name: "Study Library" })).toBeVisible();
    await expect(page.locator("main ul > li a[href^='/library/']")).toHaveCount(11);
    await expectAccessible(page, "library home");

    await page.getByLabel("Search all notes").fill("deadlock");
    const hits = page.locator("main section[aria-label='Search results'] li a");
    await expect(hits.first()).toBeVisible();
    expect(await hits.count()).toBeGreaterThan(3);
    await page.getByLabel("Search all notes").fill("zzzzqqq");
    await expect(page.getByText("No notes match")).toBeVisible();

    await page.getByLabel("Search all notes").fill("");
    await page.getByRole("link", { name: /Operating Systems/ }).click();
    await expect(page).toHaveURL(/\/library\/os$/);
    await expect(page.getByRole("heading", { level: 1, name: "Operating Systems" })).toBeVisible();
    await expect(page.getByRole("heading", { level: 2, name: "Textbook chapters" })).toBeVisible();
    await expect(page.getByRole("heading", { level: 2, name: "Interview Q&A" })).toBeVisible();
    await expectAccessible(page, "library subject");

    await page.getByLabel("Search this subject").fill("paging");
    await page.locator("main li a", { hasText: "Paging" }).first().click();
    await expect(page).toHaveURL(/\/library\/os\/interview\/paging$/);
    await expect(page.getByRole("heading", { level: 1 })).toHaveText("Paging");
    await expect(page.getByText(/Source: CS Fundamentals Interview/)).toBeVisible();
    await expectAccessible(page, "library note");

    await page.getByRole("button", { name: "Mark as read" }).click();
    await page.goto("/library/os");
    await expect(page.getByText(/^1 of \d+ notes read$/)).toBeVisible();
  });

  test("diagrams (Mermaid) and maths (KaTeX) render", async ({ page }) => {
    await page.goto("/library/os/interview/thrashing");
    const svg = page.locator("article svg[aria-label='Diagram']").first();
    await expect(svg).toBeVisible({ timeout: 20_000 });
    expect(await page.locator("article pre code.language-mermaid").count()).toBe(0);
    // wide diagrams stay readable (they scroll instead of shrinking) and can be expanded
    await page.goto("/library/cn/textbook/04-data-link-layer");
    await expect(page.locator("article svg[aria-label='Diagram']").first()).toBeVisible({ timeout: 20_000 });
    await expectAccessible(page, "note with diagrams");
    await page.getByRole("button", { name: "Expand diagram" }).first().click();
    await expect(page.getByRole("dialog").locator("svg[aria-label='Diagram']")).toBeVisible();
    await page.keyboard.press("Escape");
    await page.goto("/library/toc/textbook/05-context-free-grammars-cfg");
    await expect(page.locator("article .katex").first()).toBeVisible();
  });

  test("the original system-design chapters keep working, old links redirect", async ({ page, request }) => {
    await page.goto("/library/05-consistent-hashing");
    await expect(page).toHaveURL(/\/library\/system-design\/case-studies\/05-consistent-hashing$/);
    await expect(page.getByRole("heading", { level: 1 })).toHaveText("Consistent Hashing");
    const img = page.locator("article img").first();
    await img.scrollIntoViewIfNeeded();
    await expect.poll(() => img.evaluate((e: HTMLImageElement) => e.complete && e.naturalWidth > 0)).toBe(true);
    expect((await request.get("/library/99-nope")).status()).toBe(404);
    expect((await request.get("/library/os/nope/paging")).status()).toBe(404);
  });

  test("every note renders and every local image exists", async ({ request }) => {
    test.setTimeout(300_000);
    const urls = (await (await request.get("/library-index.json")).json()) as { u: string }[];
    expect(urls.length).toBeGreaterThan(400);
    const images = new Set<string>();
    for (const { u } of urls) {
      const res = await request.get(u);
      expect(res.status(), u).toBe(200);
      for (const m of (await res.text()).matchAll(/src="(\/notes\/[^"]+)"/g)) images.add(m[1]);
    }
    for (const src of images) expect((await request.get(src)).status(), src).toBe(200);
  });

  test("sources page credits every bundled repo and names what was left out", async ({ page }) => {
    await page.goto("/library/sources");
    await expect(page.getByRole("heading", { name: "Sources & licences" })).toBeVisible();
    for (const name of ["CS Fundamentals", "The System Design Primer", "Awesome Low-Level Design"]) await expect(page.getByRole("link", { name, exact: true })).toBeVisible();
    await expect(page.getByText("Left out on purpose")).toBeVisible();
    await expectAccessible(page, "library sources");
  });
});
