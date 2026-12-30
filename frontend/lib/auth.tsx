"use client";
import { useQueryClient } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import { createContext, useCallback, useContext, useEffect, useMemo, useState } from "react";
import { api, refreshSession, tokenStore } from "./api";
import { LOGIN_VIA_KEY } from "./auth0";
import type { Profile } from "./types";

type State = "loading" | "authed" | "anon";
type Ctx = {
  user: Profile | null; state: State;
  login(email: string, password: string): Promise<void>;
  register(email: string, password: string, displayName: string): Promise<void>;
  logout(): Promise<void>;
  reload(): Promise<void>;
};
const AuthContext = createContext<Ctx | null>(null);

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [user, setUser] = useState<Profile | null>(null);
  const [state, setState] = useState<State>("loading");
  const qc = useQueryClient();

  const load = useCallback(async () => {
    try { setUser(await api<Profile>("/users/me")); setState("authed"); }
    catch { setUser(null); setState("anon"); }
  }, []);

  useEffect(() => {
    let alive = true;
    (async () => {
      const ok = await refreshSession();
      if (!alive) return;
      if (ok) await load();
      else if (!tokenStore.get()) setState("anon");   // a login (e.g. the Google callback) may have finished while this silent refresh was in flight
    })();
    const unsub = tokenStore.subscribe((t) => { if (!t) { setUser(null); setState("anon"); } });
    return () => { alive = false; unsub(); };
  }, [load]);

  const value = useMemo<Ctx>(() => ({
    user, state,
    async login(email, password) {
      const r = await api<{ accessToken: string }>("/auth/login", { method: "POST", body: { email, password } });
      tokenStore.set(r.accessToken);
      qc.clear();
      await load();
    },
    async register(email, password, displayName) {
      await api("/auth/register", { method: "POST", body: { email, password, displayName } });
      const r = await api<{ accessToken: string }>("/auth/login", { method: "POST", body: { email, password } });
      tokenStore.set(r.accessToken);
      qc.clear();
      await load();
    },
    async logout() {
      try { await fetch("/api/auth/logout", { method: "POST", headers: { "X-Requested-With": "codetrack" } }); } catch { /* offline: still clear locally */ }
      tokenStore.set(null);
      qc.clear();
      // Signed in through Auth0? End its single-sign-on session as well (it returns to /login), otherwise the next "Continue with Google" would sign straight back in.
      try {
        // eslint-disable-next-line @next/next/no-location-assign-relative-destination -- a server redirect to Auth0, not a Next.js page
        if (localStorage.getItem(LOGIN_VIA_KEY) === "auth0") { localStorage.removeItem(LOGIN_VIA_KEY); window.location.assign("/api/auth/auth0/logout"); }
      } catch { /* storage unavailable */ }
    },
    reload: load,
  }), [user, state, qc, load]);

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const c = useContext(AuthContext);
  if (!c) throw new Error("useAuth outside AuthProvider");
  return c;
}

/** Redirects anonymous visitors to /login and renders nothing until the session check is done. */
export function RequireAuth({ children }: { children: React.ReactNode }) {
  const { state } = useAuth();
  const router = useRouter();
  useEffect(() => {
    if (state === "anon") router.replace(`/login?next=${encodeURIComponent(window.location.pathname + window.location.search)}`);
  }, [state, router]);
  if (state !== "authed") return <div className="p-8 text-sm text-muted-foreground" role="status">Checking your session…</div>;
  return <>{children}</>;
}
