import { expect, test } from "@playwright/test";
import { expectAccessible, register } from "./helpers";

// Runs against the real backend and a real signed-in user: the quiz needs no AI, only the schedule table.
test.describe("interview quiz", () => {
  test("signed-out visitors are sent to log in", async ({ page }) => {
    await page.goto("/library/quiz");
    await expect(page).toHaveURL(/\/login\?next=%2Flibrary%2Fquiz/);
  });

  test("a session schedules cards, repeats a missed one, and the progress survives a reload", async ({ page }) => {
    await register(page);
    await page.goto("/library");
    await page.getByRole("link", { name: "Interview quiz" }).click();
    await expect(page).toHaveURL(/\/library\/quiz$/);
    await expect(page.getByRole("heading", { level: 1, name: "Interview quiz" })).toBeVisible();
    await page.getByLabel("Subject").selectOption("os");
    await expect(page.getByText(/10 new questions in this session/)).toBeVisible();
    await expect(page.getByLabel("Your quiz progress").getByText("Learned")).toBeVisible();
    await expectAccessible(page, "quiz start");

    await page.getByRole("button", { name: "Start session" }).click();
    await expect(page.getByText("Question 1 of 10")).toBeVisible();
    await expect(page.getByRole("button", { name: /Good/ })).toHaveCount(0);                 // the rating buttons wait for the answer
    await page.getByRole("button", { name: /Show answer/ }).click();
    await expectAccessible(page, "quiz card with answer");
    await expect(page.getByRole("button", { name: /^Again/ })).toContainText("back in 1 day");
    await expect(page.getByRole("button", { name: /^Good/ })).toContainText("back in 2 days");
    await expect(page.getByRole("button", { name: /^Easy/ })).toContainText("back in 4 days");

    const first = await page.getByRole("heading", { level: 2 }).first().textContent();
    await page.getByRole("button", { name: /^Again/ }).click();                                 // a miss
    await expect(page.getByText("Question 1 of 10")).toHaveCount(0);
    await expect(page.getByText("Question 2 of 10")).toBeVisible();
    await page.keyboard.press("Space");                                                         // keyboard: reveal, then rate with 3 (Good)
    await page.keyboard.press("3");
    await expect(page.getByText("Question 3 of 10")).toBeVisible();

    for (let n = 3; n <= 10; n++) {                                                             // the rest are Easy (each answer is saved before the next card shows)
      await page.keyboard.press("Space"); await page.keyboard.press("4");
      if (n < 10) await expect(page.getByText(`Question ${n + 1} of 10`)).toBeVisible();
    }
    await expect(page.getByText(/second try/)).toBeVisible();                                   // the missed card comes round again
    await expect(page.getByRole("heading", { level: 2 }).first()).toHaveText(first!.trim());
    await page.keyboard.press("Space"); await page.keyboard.press("3");
    await expect(page.getByRole("heading", { name: "Session complete" })).toBeVisible();
    await expect(page.getByText("You reviewed 10 questions, and 1 will come back tomorrow.")).toBeVisible();
    await expectAccessible(page, "quiz finished");

    await page.getByRole("button", { name: "Back to the quiz" }).click();
    await page.reload();                                                                        // saved on the server, not in the browser
    const stats = page.getByLabel("Your quiz progress");
    await expect(stats.getByText("Learned").locator("..")).toContainText("10");
    await expect(stats.getByText("Reviewed today").locator("..")).toContainText("10");
    await page.getByLabel("Subject").selectOption("os");
    await expect(page.getByText(/10 new questions in this session/)).toBeVisible();             // the 10 learned are not offered again (84 of 94 left)

    page.once("dialog", (d) => d.accept());
    await page.getByRole("button", { name: "Reset quiz progress" }).click();
    await expect(stats.getByText("Learned").locator("..")).toContainText("0");
  });

  test("'Quiz yourself' on a note limits the session to that note's questions", async ({ page }) => {
    await register(page);
    await page.goto("/library/os/interview/deadlock-management");
    await page.getByRole("link", { name: /Quiz yourself \(\d+\)/ }).click();
    await expect(page).toHaveURL(/\/library\/quiz\?note=%2Flibrary%2Fos%2Finterview%2Fdeadlock-management|\/library\/quiz\?note=\/library\/os\/interview\/deadlock-management/);
    await expect(page.getByText(/Only this note:/)).toBeVisible();
    await page.getByRole("button", { name: "Start session" }).click();
    await expect(page.getByRole("link", { name: /deadlock/i }).first()).toBeVisible();          // every card names this note
    await expect(page.getByText(/Question 1 of [1-9]\d?$/)).toBeVisible();
    await page.getByRole("button", { name: "End session" }).click();
    await expect(page.getByRole("button", { name: "Start session" })).toBeVisible();
  });
});
