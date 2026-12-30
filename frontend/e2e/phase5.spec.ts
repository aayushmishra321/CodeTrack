import { expect, test, type Page } from "@playwright/test";
import AxeBuilder from "@axe-core/playwright";
import { expectAccessible, register } from "./helpers";

// Needs the real sandbox: docker compose --profile judge0 up -d, backend with EXECUTION_ENABLED=true (native problems are validated at startup).
// Pasting (not typing) keeps Monaco's auto-indent from re-indenting the code.
const setCode = async (page: Page, code: string) => {
  await page.locator(".monaco-editor").first().waitFor();
  await page.evaluate((c) => navigator.clipboard.writeText(c), code);
  await page.locator(".monaco-editor .view-lines").first().click();
  await page.keyboard.press("Control+A");
  await page.keyboard.press("Control+V");
};
const usePython = async (page: Page) => { await page.getByLabel("Language", { exact: true }).selectOption("python"); };
test.use({ permissions: ["clipboard-read", "clipboard-write"] });

const PY_TWO_SUM = "import sys\ndata = sys.stdin.read().split()\nn = int(data[0]); a = list(map(int, data[1:1+n])); t = int(data[1+n])\nseen = {}\nfor i, v in enumerate(a):\n    if t - v in seen:\n        print(seen[t - v], i); break\n    seen[v] = i\n";

test.describe("coding workspace", () => {
  test("lists native problems, runs samples, judges a submission and shows it as verified", async ({ page }) => {
    await register(page);
    await page.goto("/workspace");
    await expect(page.getByRole("heading", { name: "Coding Workspace" })).toBeVisible();
    await expect(page.getByRole("link", { name: /Two Sum/ }).first()).toBeVisible();
    await expectAccessible(page, "workspace home");

    await page.getByRole("link", { name: /Two Sum/ }).first().click();
    await expect(page.getByText("Native · judged")).toBeVisible();
    await expect(page.getByRole("heading", { name: "Two Sum" }).first()).toBeVisible();
    await expect(page.getByText("Hidden", { exact: false }).first()).toBeAttached();

    await usePython(page);
    await expectAccessible(page, "workspace problem");
    await page.evaluate(() => localStorage.setItem("theme", "dark"));
    await page.reload();
    await expect(page.locator("html")).toHaveClass(/dark/);
    await page.locator(".monaco-editor").first().waitFor();
    await usePython(page);
    const dark = await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa"]).exclude(".monaco-editor").analyze();   // Monaco ships its own accessibility layer
    expect(dark.violations.filter((v) => v.impact === "serious" || v.impact === "critical").map((v) => v.id), "a11y after theme toggle").toEqual([]);
    // the unchanged starter code is wrong: samples fail with a visible comparison
    await page.getByRole("button", { name: "Run samples" }).click();
    await expect(page.getByText("Some sample tests failed")).toBeVisible({ timeout: 30_000 });
    await expect(page.getByText("not a submission and not verified")).toBeVisible();

    await setCode(page, PY_TWO_SUM);
    await page.getByRole("button", { name: "Run samples" }).click();
    await expect(page.getByText("All sample tests passed")).toBeVisible({ timeout: 30_000 });

    await page.getByRole("button", { name: "Submit" }).click();
    await expect(page.getByText("Accepted").first()).toBeVisible({ timeout: 60_000 });
    await expect(page.getByText("Judge-verified").first()).toBeVisible();
    await expect(page.getByText(/10 \/ 10 tests passed/)).toBeVisible();

    await page.goto("/submissions");
    await expect(page.getByRole("heading", { name: "Judged submissions" })).toBeVisible();
    await expect(page.getByRole("link", { name: "Two Sum" }).first()).toBeVisible();
    await expect(page.getByText("Verified", { exact: true }).first()).toBeVisible();

    await page.goto("/overview");
    await expect(page.getByText("100%")).toBeVisible();   // accuracy is computed from judged submissions only
  });

  test("a draft survives a reload and a custom-input run is labelled not judged", async ({ page }) => {
    await register(page);
    await page.goto("/workspace/climbing-stairs");
    await expect(page.getByText("Native · judged")).toBeVisible();
    await usePython(page);
    await setCode(page, "# my unfinished draft\n");
    await expect(page.getByText("Draft saved")).toBeVisible({ timeout: 10_000 });
    await page.reload();
    await usePython(page);
    await expect(page.locator(".monaco-editor .view-lines").first()).toContainText("my unfinished draft");

    await page.getByLabel("Custom input (leave empty to run the sample tests)").fill("hello");
    await setCode(page, "print(input().upper())\n");
    await page.getByRole("button", { name: "Run", exact: true }).click();
    await expect(page.getByText("HELLO")).toBeVisible({ timeout: 30_000 });
    await expect(page.getByText(/not judged/)).toBeVisible();
  });

  test("any catalog problem opens as a scratchpad that is never judged", async ({ page }) => {
    await register(page);
    await page.goto("/problems/3sum");
    await expect(page.getByRole("link", { name: "Open scratchpad" })).toBeVisible();
    await page.getByRole("link", { name: "Open scratchpad" }).click();
    await expect(page.getByText("Scratchpad · not judged")).toBeVisible();
    await expect(page.getByRole("button", { name: "Submit" })).toHaveCount(0);
  });
});

test.describe("coding workspace responsive @mobile", () => {
  test("the workspace stacks on a phone without horizontal overflow", async ({ page }) => {
    await register(page);
    for (const path of ["/workspace", "/workspace/two-sum"]) {
      await page.goto(path);
      await page.locator("h1").first().waitFor();
      if (path.includes("two-sum")) await page.locator(".monaco-editor").first().waitFor();
      const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
      expect(overflow, `horizontal overflow on ${path}`).toBeLessThanOrEqual(1);
    }
    await expect(page.getByRole("button", { name: "Submit" })).toBeVisible();
  });
});
