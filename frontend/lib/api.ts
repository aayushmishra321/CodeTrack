/** Fetch wrapper: Bearer token kept in memory only, silent single-flight refresh via the HttpOnly cookie, problem+json errors. */
export class ApiError extends Error {
  constructor(public status: number, message: string) { super(message); }
}

let accessToken: string | null = null;
let refreshing: Promise<boolean> | null = null;
const listeners = new Set<(t: string | null) => void>();

export const tokenStore = {
  get: () => accessToken,
  set(t: string | null) { accessToken = t; listeners.forEach((l) => l(t)); },
  subscribe(l: (t: string | null) => void) { listeners.add(l); return () => { listeners.delete(l); }; },
};

type Query = Record<string, string | number | boolean | undefined | null | (string | number)[]>;

export function qs(q?: Query) {
  const p = new URLSearchParams();
  for (const [k, v] of Object.entries(q ?? {})) {
    if (v === undefined || v === null || v === "" || v === false) continue;
    if (Array.isArray(v)) v.forEach((x) => p.append(k, String(x)));
    else p.set(k, String(v));
  }
  const s = p.toString();
  return s ? `?${s}` : "";
}

async function parseError(res: Response) {
  let msg = `Request failed (${res.status})`;
  try {
    const j = await res.json();
    msg = j.detail || j.message || j.title || msg;
  } catch { /* not json */ }
  return new ApiError(res.status, msg);
}

export function refreshSession(): Promise<boolean> {
  refreshing ??= (async () => {
    const before = accessToken;
    // A failed refresh only clears the token it started with: a login that completed meanwhile (e.g. the Google callback) must not be signed out by it.
    const fail = () => { if (accessToken === before) tokenStore.set(null); return false; };
    try {
      const res = await fetch("/api/auth/refresh", { method: "POST", headers: { "X-Requested-With": "codetrack" } });
      if (!res.ok) return fail();
      tokenStore.set((await res.json()).accessToken);
      return true;
    } catch { return fail(); }
    finally { setTimeout(() => { refreshing = null; }, 0); }
  })();
  return refreshing;
}

export async function api<T = unknown>(path: string, opts: { method?: string; body?: unknown; query?: Query; signal?: AbortSignal; noRetry?: boolean } = {}): Promise<T> {
  const url = `/api${path}${qs(opts.query)}`;
  const doFetch = () => fetch(url, {
    method: opts.method ?? "GET", signal: opts.signal,
    headers: { ...(opts.body !== undefined ? { "Content-Type": "application/json" } : {}), ...(accessToken ? { Authorization: `Bearer ${accessToken}` } : {}) },
    body: opts.body !== undefined ? JSON.stringify(opts.body) : undefined,
  });
  let res = await doFetch();
  if (res.status === 401 && !opts.noRetry && accessToken && !path.startsWith("/auth/")) {
    if (await refreshSession()) res = await doFetch();
  }
  if (!res.ok) throw await parseError(res);
  if (res.status === 204) return undefined as T;
  const text = await res.text();
  return (text ? JSON.parse(text) : undefined) as T;
}
