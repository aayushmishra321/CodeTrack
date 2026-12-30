"use client";
import { useQuery } from "@tanstack/react-query";
import { api } from "./api";

/** Remembers that THIS browser signed in through Auth0, so sign-out can also end the Auth0 (single sign-on) session. */
export const LOGIN_VIA_KEY = "ct-login-via";

/** Messages for the stable error codes the backend puts in /login?error=... (Auth0's own text is never shown or reflected). */
export const AUTH0_ERRORS: Record<string, string> = {
  auth0_denied: "Google sign-in was cancelled.",
  auth0_state: "Your sign-in session expired or was started in another browser. Please try again.",
  auth0_failed: "We couldn't complete Google sign-in. Please try again in a moment.",
  auth0_unverified_email: "Google reports that this email address is not verified, so it can't be used to sign in.",
  account_disabled: "This account has been disabled. Contact an administrator.",
  auth0_not_configured: "Google sign-in isn't set up on this server.",
  exchange_failed: "That sign-in link expired or was already used. Please try again.",
};

export function useAuth0Status() {
  return useQuery({ queryKey: ["auth0-status"], queryFn: () => api<{ enabled: boolean }>("/auth/auth0/status"), staleTime: 5 * 60_000, retry: 1 });
}

/** Same-site relative paths only (blocks open redirects such as //evil.example). */
export function safeNext(next: string | null | undefined): string {
  return next && next.startsWith("/") && !next.startsWith("//") && !next.startsWith("/\\") ? next : "/overview";
}
