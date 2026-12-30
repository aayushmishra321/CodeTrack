"use client";
import { Eye, EyeOff, Loader2, Lock, Mail, User } from "lucide-react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { useState } from "react";
import { LogoMark } from "@/components/app/auth-brand";
import { cn } from "@/lib/utils";

export type AuthField = {
  name: string; label: string; type?: string; autoComplete?: string; hint?: string; required?: boolean; placeholder?: string;
  /** Minimum length checked in the browser before submitting (the server still validates). */
  minLength?: number;
  /** Name of another field whose value this one must equal (confirm password). */
  matches?: string;
};

const ICONS = { email: Mail, password: Lock, text: User } as const;
const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

/** Sign in / Sign up switch shown on the login and register cards. */
export function AuthTabs() {
  const path = usePathname();
  const tab = (href: string, label: string) => (
    <Link href={href} aria-current={path === href ? "page" : undefined}
      className={cn("flex-1 rounded-full py-2 text-center text-sm font-medium transition-all", path === href ? "btn-3d" : "text-muted-foreground hover:text-foreground")}>{label}</Link>
  );
  return <div className="mb-6 flex rounded-full border bg-muted p-1 shadow-inner">{tab("/login", "Log in")}{tab("/register", "Sign up")}</div>;
}

/** Icon + title + subtitle block at the top of every auth card. */
export function AuthHeading({ title, subtitle }: { title: string; subtitle: React.ReactNode }) {
  return (
    <div className="mb-6 text-center">
      <LogoMark className="mx-auto mb-4 size-16" />
      <h1 className="text-2xl font-semibold tracking-tight">{title}</h1>
      <p className="mt-1.5 text-sm text-muted-foreground">{subtitle}</p>
    </div>
  );
}

export const authLink = "font-medium text-blue-600 underline-offset-4 transition hover:underline dark:text-teal-300";

function validate(fields: AuthField[], v: Record<string, string>) {
  const errs: Record<string, string> = {};
  for (const f of fields) {
    const val = v[f.name] ?? "";
    if (f.required !== false && !val.trim()) errs[f.name] = `${f.label} is required.`;
    else if (f.type === "email" && !EMAIL.test(val.trim())) errs[f.name] = "Enter a valid email address.";
    else if (f.minLength && val.length < f.minLength) errs[f.name] = `Use at least ${f.minLength} characters.`;
    else if (f.matches && val !== v[f.matches]) errs[f.name] = "The passwords don't match.";
  }
  return errs;
}

function AuthInput({ f, error, describedBy }: { f: AuthField; error?: string; describedBy?: string }) {
  const [show, setShow] = useState(false);
  const isPw = f.type === "password";
  const Icon = isPw ? ICONS.password : f.type === "email" ? ICONS.email : ICONS.text;
  return (
    <div className="group relative">
      <Icon aria-hidden className="pointer-events-none absolute left-3.5 top-1/2 size-4 -translate-y-1/2 text-muted-foreground transition-colors group-focus-within:text-blue-600 dark:group-focus-within:text-teal-300" />
      <input id={f.name} name={f.name} type={isPw && show ? "text" : f.type ?? "text"} autoComplete={f.autoComplete} placeholder={f.placeholder}
        required={f.required !== false} aria-invalid={error ? true : undefined} aria-describedby={describedBy}
        className={cn("h-12 w-full rounded-xl border bg-white/80 pl-10 dark:bg-white/5 text-sm shadow-sm transition placeholder:text-muted-foreground/70 hover:border-blue-400 focus:border-blue-500 focus:outline-none focus:ring-4 focus:ring-blue-500/15",
          isPw ? "pr-11" : "pr-3", error ? "border-danger" : "border-input")} />
      {isPw && (
        <button type="button" onClick={() => setShow((s) => !s)} aria-label={show ? "Hide password" : "Show password"} aria-pressed={show}
          className="absolute right-1.5 top-1/2 grid size-9 -translate-y-1/2 place-items-center rounded-lg text-muted-foreground transition hover:bg-muted hover:text-foreground">
          {show ? <EyeOff className="size-4" aria-hidden /> : <Eye className="size-4" aria-hidden />}
        </button>
      )}
    </div>
  );
}

export function AuthForm({ fields, submit, onSubmit, error }: { fields: AuthField[]; submit: string; onSubmit: (v: Record<string, string>) => Promise<void>; error?: string | null }) {
  const [busy, setBusy] = useState(false);
  const [errors, setErrors] = useState<Record<string, string>>({});
  return (
    <form className="space-y-4" noValidate onSubmit={async (e) => {
      e.preventDefault();
      const fd = new FormData(e.currentTarget);
      const values = Object.fromEntries([...fd.entries()].map(([k, v]) => [k, String(v)]));
      const errs = validate(fields, values);
      setErrors(errs);
      if (Object.keys(errs).length) { (e.currentTarget.querySelector(`[name="${Object.keys(errs)[0]}"]`) as HTMLElement | null)?.focus(); return; }
      setBusy(true);
      try { await onSubmit(values); } finally { setBusy(false); }
    }}>
      {fields.map((f) => {
        const err = errors[f.name];
        const ids = [err ? `${f.name}-error` : null, f.hint ? `${f.name}-hint` : null, error ? "form-error" : null].filter(Boolean).join(" ") || undefined;
        return (
          <div key={f.name} className="space-y-1.5">
            <label htmlFor={f.name} className="text-sm font-medium">{f.label}</label>
            <AuthInput f={f} error={err} describedBy={ids} />
            {err ? <p id={`${f.name}-error`} className="text-xs text-danger">{err}</p> : f.hint && <p id={`${f.name}-hint`} className="text-xs text-muted-foreground">{f.hint}</p>}
          </div>
        );
      })}
      {error && <p id="form-error" role="alert" className="rounded-xl border border-danger/30 bg-hard-soft px-3.5 py-2.5 text-sm text-danger">{error}</p>}
      <button type="submit" disabled={busy}
        className="inline-flex h-11 w-full items-center justify-center gap-2 rounded-xl bg-gradient-to-r from-blue-600 to-teal-500 text-sm font-semibold text-white shadow-lg shadow-blue-600/25 transition hover:shadow-xl hover:shadow-blue-600/30 focus-visible:outline-offset-4 disabled:pointer-events-none disabled:opacity-70">
        {busy && <Loader2 className="size-4 animate-spin" aria-hidden />}{busy ? "Please wait…" : submit}
      </button>
    </form>
  );
}
