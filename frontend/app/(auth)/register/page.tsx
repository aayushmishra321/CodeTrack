"use client";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { AuthForm, AuthHeading, AuthTabs, authLink } from "@/components/app/auth-form";
import { GoogleButton, OrDivider } from "@/components/app/google-button";
import { useAuth } from "@/lib/auth";
import { usePageTitle } from "@/lib/use-title";

export default function RegisterPage() {
  const { register } = useAuth();
  const router = useRouter();
  const [error, setError] = useState<string | null>(null);
  usePageTitle("Create account");
  return (
    <>
      <AuthTabs />
      <AuthHeading title="Welcome to CodeTrack" subtitle="Create your account to start tracking." />
      <GoogleButton />
      <OrDivider />
      <AuthForm submit="Create account" error={error}
        fields={[
          { name: "displayName", label: "Full name", autoComplete: "name", placeholder: "Ada Lovelace" },
          { name: "email", label: "Email address", type: "email", autoComplete: "email", placeholder: "you@example.com" },
          { name: "password", label: "Password", type: "password", autoComplete: "new-password", hint: "At least 10 characters.", minLength: 10 },
          { name: "confirmPassword", label: "Confirm password", type: "password", autoComplete: "new-password", matches: "password" },
        ]}
        onSubmit={async (v) => {
          setError(null);
          try { await register(v.email, v.password, v.displayName); router.replace("/overview"); }
          catch (e) { setError(e instanceof Error ? e.message : "Registration failed"); }
        }} />
      <p className="mt-5 text-center text-sm text-muted-foreground">Already have an account? <Link href="/login" className={authLink}>Sign In</Link></p>
    </>
  );
}
