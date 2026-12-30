"use client";
import Link from "next/link";
import { useState } from "react";
import { AuthForm, AuthHeading, authLink } from "@/components/app/auth-form";
import { api } from "@/lib/api";
import { usePageTitle } from "@/lib/use-title";

export default function ForgotPasswordPage() {
  const [sent, setSent] = useState(false);
  const [error, setError] = useState<string | null>(null);
  usePageTitle("Reset password");
  return (
    <>
      <AuthHeading title="Forgot Password?" subtitle={sent ? "Check your inbox." : "Enter the email you registered with. We'll send a link to choose a new password — it expires soon and works once. Google-only accounts have no password to reset."} />
      {sent ? (
        <p role="status" className="rounded-xl bg-accent-soft px-4 py-3 text-sm">If that account exists, a reset link has been sent.</p>
      ) : (
        <>
          <AuthForm submit="Send Reset Link" error={error} fields={[{ name: "email", label: "Email", type: "email", autoComplete: "email", placeholder: "you@example.com" }]}
            onSubmit={async (v) => { setError(null); try { await api("/auth/forgot-password", { method: "POST", body: { email: v.email } }); setSent(true); } catch (e) { setError(e instanceof Error ? e.message : "Failed"); } }} />
        </>
      )}
      <p className="mt-5 text-center text-sm"><Link href="/login" className={authLink}>← Back to Sign In</Link></p>
    </>
  );
}
