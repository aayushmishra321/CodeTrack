"use client";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { Suspense, useEffect, useState } from "react";
import { Button } from "@/components/ui/button";
import { tokenStore } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import { AUTH0_ERRORS, LOGIN_VIA_KEY, safeNext } from "@/lib/auth0";
import { usePageTitle } from "@/lib/use-title";

// The one-time code may be redeemed once. React Strict Mode runs effects twice in development, so share a single in-flight request per code.
const inflight = new Map<string, Promise<string>>();
function redeem(code: string): Promise<string> {
  let p = inflight.get(code);
  if (!p) {
    p = fetch("/api/auth/auth0/exchange", { method: "POST", headers: { "X-Requested-With": "codetrack", "Content-Type": "application/json" }, body: JSON.stringify({ token: code }) })
      .then(async (r) => { if (!r.ok) throw new Error("exchange_failed"); return (await r.json()).accessToken as string; });
    inflight.set(code, p);
  }
  return p;
}

function Callback() {
  usePageTitle("Signing you in");
  const params = useSearchParams();
  const router = useRouter();
  const { reload } = useAuth();
  const code = params.get("code");
  const next = safeNext(params.get("next"));
  const [error, setError] = useState<string | null>(code ? null : AUTH0_ERRORS.exchange_failed);

  useEffect(() => {
    if (!code) return;
    let alive = true;
    redeem(code).then(async (token) => {
      tokenStore.set(token);
      try { localStorage.setItem(LOGIN_VIA_KEY, "auth0"); } catch { /* private mode: sign-out then only ends the local session */ }
      await reload();
      if (alive) router.replace(next);
    }).catch(() => { if (alive) setError(AUTH0_ERRORS.exchange_failed); });
    return () => { alive = false; };
  }, [code, next, reload, router]);

  if (error) {
    return (
      <div role="alert">
        <h1 className="mb-2 text-2xl font-semibold tracking-tight">Sign-in failed</h1>
        <p className="mb-4 text-sm text-muted-foreground">{error}</p>
        <Button asChild variant="primary"><Link href="/login">Back to sign in</Link></Button>
      </div>
    );
  }
  return (
    <div role="status" aria-live="polite">
      <h1 className="mb-2 text-2xl font-semibold tracking-tight">Signing you in…</h1>
      <p className="text-sm text-muted-foreground">Finishing your Google sign-in.</p>
    </div>
  );
}

export default function AuthCallbackPage() { return <Suspense><Callback /></Suspense>; }
