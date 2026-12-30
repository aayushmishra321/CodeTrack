"use client";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { Suspense, useState } from "react";
import { toast } from "sonner";
import { AuthForm, AuthHeading, authLink } from "@/components/app/auth-form";
import { api } from "@/lib/api";
import { usePageTitle } from "@/lib/use-title";

function ResetForm() {
  const token = useSearchParams().get("token") ?? "";
  const router = useRouter();
  const [error, setError] = useState<string | null>(null);
  usePageTitle("Choose a new password");
  if (!token) return (
    <>
      <AuthHeading title="Link not valid" subtitle="This reset link is incomplete." />
      <p role="alert" className="rounded-xl border border-danger/30 bg-hard-soft px-3.5 py-2.5 text-sm text-danger">This link is missing its token. <Link href="/forgot-password" className="underline">Request a new one</Link>.</p>
    </>
  );
  return (
    <>
      <AuthHeading title="Choose a new password" subtitle="Pick something at least 10 characters long." />
      <AuthForm submit="Reset Password" error={error} fields={[
        { name: "newPassword", label: "New password", type: "password", autoComplete: "new-password", hint: "At least 10 characters.", minLength: 10 },
        { name: "confirmNewPassword", label: "Confirm new password", type: "password", autoComplete: "new-password", matches: "newPassword" },
      ]}
        onSubmit={async (v) => {
          setError(null);
          try { await api("/auth/reset-password", { method: "POST", body: { token, newPassword: v.newPassword } }); toast.success("Password updated. Please sign in."); router.replace("/login"); }
          catch (e) { setError(e instanceof Error ? e.message : "Reset failed"); }
        }} />
      <p className="mt-5 text-center text-sm"><Link href="/login" className={authLink}>← Back to Sign In</Link></p>
    </>
  );
}
export default function ResetPasswordPage() { return <Suspense><ResetForm /></Suspense>; }
