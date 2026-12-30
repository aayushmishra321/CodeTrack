"use client";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { Suspense, useState } from "react";
import { AuthForm, AuthHeading, AuthTabs, authLink } from "@/components/app/auth-form";
import { GoogleButton, OrDivider } from "@/components/app/google-button";
import { useAuth } from "@/lib/auth";
import { AUTH0_ERRORS, safeNext } from "@/lib/auth0";
import { usePageTitle } from "@/lib/use-title";

function LoginForm() {
  const { login } = useAuth();
  const router = useRouter();
  const params = useSearchParams();
  const next = params.get("next");
  const urlError = params.get("error");
  const [error, setError] = useState<string | null>(null);
  usePageTitle("Sign in");
  return (
    <>
      <AuthTabs />
      <AuthHeading title="Welcome Back!" subtitle="Sign in to continue to CodeTrack." />
      {urlError && !error && <p role="alert" className="mb-4 rounded-xl border border-danger/40 bg-danger/10 px-3 py-2 text-sm text-danger">{AUTH0_ERRORS[urlError] ?? "Sign-in failed. Please try again."}</p>}
      <GoogleButton next={next} />
      <OrDivider />
      <AuthForm submit="Sign in" error={error}
        fields={[{ name: "email", label: "Email", type: "email", autoComplete: "email", placeholder: "you@example.com" }, { name: "password", label: "Password", type: "password", autoComplete: "current-password", placeholder: "Your password" }]}
        onSubmit={async (v) => {
          setError(null);
          try { await login(v.email, v.password); router.replace(safeNext(next)); }
          catch (e) { setError(e instanceof Error ? e.message : "Sign in failed"); }
        }} />
      <div className="mt-5 space-y-2 text-center text-sm">
        <p><Link href="/forgot-password" className={authLink}>Forgot your password?</Link></p>
        <p className="text-muted-foreground">Don&apos;t have an account? <Link href="/register" className={authLink}>Sign Up</Link></p>
      </div>
    </>
  );
}
export default function LoginPage() { return <Suspense><LoginForm /></Suspense>; }
