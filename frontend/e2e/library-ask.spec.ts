import { expect, test } from "@playwright/test";
import { expectAccessible, register } from "./helpers";

// The AI endpoint is stubbed (no Gemini call, no quota), everything else is the real app with a real signed-in user.
const STATUS = { enabled: true, model: "stub", dailyLimit: 30, usedToday: 0, maxQuestionChars: 2000 };
const reply = (answer: string, extra = {}) => ({ answer, grounded: true, remainingToday: 29, advisory: true,
  sources: [{ n: 1, title: "Deadlocks", href: "/library/os/textbook/05-deadlocks", subject: "Operating Systems", section: "Textbook chapters", heading: "The Four Conditions" }], ...extra });

test.describe("ask the library", () => {
  test("signed-out visitors are sent to log in", async ({ page }) => {
    await page.goto("/library/ask");
    await expect(page).toHaveURL(/\/login\?next=%2Flibrary%2Fask/);
  });

  test("asks in Hinglish, shows the answer with sources, keeps the conversation for follow-ups", async ({ page }) => {
    await register(page);
    const bodies: { question: string; history: { role: string; text: string }[]; focus?: string }[] = [];
    await page.route("**/api/library/status", (r) => r.fulfill({ json: STATUS }));
    await page.route("**/api/library/ask", (r) => { bodies.push(r.request().postDataJSON()); return r.fulfill({ json: reply(bodies.length === 1 ? "Deadlock tab hota hai jab sab processes ek doosre ka wait karte hain [1]." : "Prevention ke liye ek condition todo [1].") }); });

    await page.goto("/library");
    await page.getByRole("link", { name: "Ask the library (AI)" }).click();
    await expect(page).toHaveURL(/\/library\/ask$/);
    await expect(page.getByRole("heading", { level: 1, name: "Ask the library" })).toBeVisible();
    await expect(page.getByText("30 of 30 AI questions left today")).toBeVisible();
    await expectAccessible(page, "ask the library");

    await page.getByRole("button", { name: /Paging aur segmentation/ }).click();       // an example chip sends it straight away
    await expect(page.getByText("Deadlock tab hota hai")).toBeVisible();
    expect(bodies[0].question).toBe("Paging aur segmentation me kya difference hai?");
    const src = page.getByRole("link", { name: /\[1\] Deadlocks/ });
    await expect(src).toHaveAttribute("href", "/library/os/textbook/05-deadlocks");
    await expect(page.getByText("Operating Systems · Textbook chapters · The Four Conditions")).toBeVisible();
    await expectAccessible(page, "ask the library with an answer");

    await page.getByLabel("Answer language").selectOption("en");
    await page.getByLabel("Your question").fill("how to prevent it?");
    await page.getByRole("button", { name: "Ask", exact: true }).click();
    await expect(page.getByText("Prevention ke liye ek condition todo")).toBeVisible();
    expect(bodies[1].question).toBe("how to prevent it?\n\nPlease answer in English.");
    expect(bodies[1].history).toEqual([{ role: "user", text: "Paging aur segmentation me kya difference hai?" }, { role: "assistant", text: "Deadlock tab hota hai jab sab processes ek doosre ka wait karte hain [1]." }]);

    await page.getByRole("button", { name: "Clear chat" }).click();
    await expect(page.getByText("Try one of these:")).toBeVisible();
  });

  test("'Ask AI about this note' focuses the question on that note; no-match answers are flagged", async ({ page }) => {
    await register(page);
    let focus: string | undefined;
    await page.route("**/api/library/status", (r) => r.fulfill({ json: STATUS }));
    await page.route("**/api/library/ask", (r) => { focus = r.request().postDataJSON().focus; return r.fulfill({ json: reply("The library does not cover that.", { grounded: false, sources: [] }) }); });

    await page.goto("/library/os/interview/paging");
    await page.getByRole("link", { name: "Ask AI about this note" }).click();
    await expect(page).toHaveURL(/\/library\/ask\?note=%2Flibrary%2Fos%2Finterview%2Fpaging|\/library\/ask\?note=\/library\/os\/interview\/paging/);
    await expect(page.getByText("Focused on:")).toContainText("Paging");
    await page.getByLabel("Your question").fill("what is a TLB?");
    await page.getByRole("button", { name: "Ask", exact: true }).click();
    await expect(page.getByText("Not found in the library")).toBeVisible();
    expect(focus).toBe("/library/os/interview/paging");
    await page.getByRole("button", { name: "Remove focus on this note" }).click();
    await expect(page.getByText("Focused on:")).toHaveCount(0);
  });

  test("shows a clear notice when the server has no AI key", async ({ page }) => {
    await register(page);
    await page.route("**/api/library/status", (r) => r.fulfill({ json: { ...STATUS, enabled: false, model: null } }));
    await page.goto("/library/ask");
    await expect(page.getByText("Ask the library is not configured on this server.")).toBeVisible();
    await expect(page.getByRole("button", { name: "Ask", exact: true })).toBeDisabled();
  });
});
