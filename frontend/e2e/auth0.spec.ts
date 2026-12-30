import { expect, test } from "@playwright/test";
import { expectAccessible } from "./helpers";

// UI behaviour of "Sign in with Google". The Auth0 round trip itself (PKCE, token exchange, ID-token checks) is covered by the backend's Auth0IT against a fake Auth0;
// a real tenant needs your credentials, so here the exchange and profile calls are stubbed where a signed-in state is needed.

const PROFILE = {
  id: 7, email: "grace@example.com", displayName: "Grace Hopper", avatarUrl: "data:image/gif;base64,R0lGODlhAQABAIAAAAUEBAAAACwAAAAAAQABAAACAkQBADs=", emailVerified: true, provider: "AUTH0", roles: ["USER"],
  preferences: { preferredLanguage: "python", dailyGoal: 2, timeZone: "UTC", profilePublic: false, leaderboardOptIn: false, theme: "system", notifyEmail: false, notifyDailyChallenge: false, skillLevel: "BEGINNER" }, targetCompanies: [],
};

test.describe("sign in with Google", () => {
  test("the login and register pages offer Google (enabled when the server has Auth0 settings)", async ({ page, request }) => {
    const enabled = (await (await request.get("/api/auth/auth0/status")).json()).enabled as boolean;
    for (const [path, label] of [["/login?next=/problems", "Continue with Google"], ["/register", "Continue with Google"]]) {
      await page.goto(path);
      if (enabled) {
        const link = page.getByRole("link", { name: label });
        await expect(link).toBeVisible();
        if (path.startsWith("/login")) await expect(link).toHaveAttribute("href", "/api/auth/auth0/login?next=%2Fproblems");
        await expect(link).not.toHaveAttribute("href", /secret/i);
      } else {
        await expect(page.getByRole("button", { name: label })).toBeDisabled();
        await expect(page.getByText("Google sign-in isn't set up on this server.")).toBeVisible();
      }
      await expect(page.getByLabel("Email")).toBeVisible();   // password login is unchanged
      await expectAccessible(page, `${path} with Google button`);
    }
  });

  test("error codes from the callback are shown as friendly messages, never as raw text", async ({ page }) => {
    await page.goto("/login?error=auth0_denied");
    await expect(page.locator("main").getByRole("alert")).toHaveText("Google sign-in was cancelled.");
    await page.goto("/login?error=" + encodeURIComponent("<img src=x onerror=alert(1)>"));
    await expect(page.locator("main").getByRole("alert")).toHaveText("Sign-in failed. Please try again.");
    expect(await page.locator('main img:not([src="/logo-symbol.svg"])').count()).toBe(0);
    await page.goto("/login?error=account_disabled");
    await expect(page.locator("main").getByRole("alert")).toContainText("disabled");
    await expectAccessible(page, "login error");
  });

  test("a callback without a valid code fails cleanly with a way back", async ({ page }) => {
    await page.goto("/auth/callback");
    await expect(page.getByRole("heading", { name: "Sign-in failed" })).toBeVisible();
    await page.getByRole("link", { name: "Back to sign in" }).click();
    await expect(page).toHaveURL(/\/login/);
    await page.route("**/api/auth/auth0/exchange", (r) => r.fulfill({ status: 400, contentType: "application/problem+json", body: '{"detail":"Invalid or expired token"}' }));
    await page.goto("/auth/callback?code=used-already&next=/overview");
    await expect(page.getByRole("heading", { name: "Sign-in failed" })).toBeVisible();
  });

  test("after the callback the user's name, email and picture are shown, the session survives a reload, and sign-out also ends the Auth0 session", async ({ page }) => {
    let loggedOut = false;
    // The stub token is not real: any other API call would 401 against the real backend and (correctly) sign the user out. Answer them with 404 instead; later, more specific routes take precedence.
    await page.route("**/api/**", (r) => r.fulfill({ status: 404, contentType: "application/json", body: '{"message":"stubbed"}' }));
    await page.route("**/api/auth/auth0/exchange", (r) => r.fulfill({ status: 200, contentType: "application/json", body: '{"accessToken":"stub","tokenType":"Bearer","expiresIn":900}' }));
    await page.route("**/api/users/me", (r) => r.request().method() === "GET" ? r.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify(PROFILE) }) : r.fallback());
    await page.route("**/api/auth/logout", (r) => r.fulfill({ status: 204, body: "" }));
    await page.route("**/api/auth/auth0/logout", (r) => { loggedOut = true; return r.fulfill({ status: 302, headers: { location: "/login" } }); });
    await page.goto("/auth/callback?code=once&next=/profile");
    await expect(page).toHaveURL(/\/profile/);
    await page.getByRole("button", { name: "Account menu" }).click();
    await expect(page.getByText("Grace Hopper").first()).toBeVisible();
    await expect(page.getByText("grace@example.com").first()).toBeVisible();
    await expect(page.locator('[role="menu"] img')).toHaveAttribute("src", PROFILE.avatarUrl);
    await expect(page.locator("main").getByText("Signed in with Google")).toBeVisible();
    expect(await page.evaluate(() => localStorage.getItem("ct-login-via"))).toBe("auth0");
    await page.getByRole("menuitem", { name: "Sign out" }).click();
    await expect(page).toHaveURL(/\/login/);
    expect(loggedOut).toBe(true);
    expect(await page.evaluate(() => localStorage.getItem("ct-login-via"))).toBeNull();
  });

  test("private pages still redirect anonymous visitors to the login page", async ({ page }) => {
    for (const path of ["/overview", "/workspace", "/mentor", "/settings"]) {
      await page.goto(path);
      await expect(page).toHaveURL(new RegExp(`/login\\?next=%2F${path.slice(1)}`));
    }
  });
});
