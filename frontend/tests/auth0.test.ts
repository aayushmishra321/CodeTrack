import { describe, expect, it } from "vitest";
import { AUTH0_ERRORS, safeNext } from "@/lib/auth0";

describe("auth0 helpers", () => {
  it("only allows same-site relative paths after login", () => {
    expect(safeNext("/problems?x=1")).toBe("/problems?x=1");
    for (const bad of ["//evil.example", "https://evil.example", "/\\evil.example", "javascript:alert(1)", "", null, undefined]) expect(safeNext(bad as string | null)).toBe("/overview");
  });
  it("has a message for every error code the backend can return", () => {
    for (const c of ["auth0_denied", "auth0_state", "auth0_failed", "auth0_unverified_email", "account_disabled", "auth0_not_configured", "exchange_failed"]) expect(AUTH0_ERRORS[c]).toBeTruthy();
  });
});
