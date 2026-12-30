"use client";
import { useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { Suspense } from "react";
import { AuthHeading, authLink } from "@/components/app/auth-form";
import { api } from "@/lib/api";
import { usePageTitle } from "@/lib/use-title";

function Verify() {
  const token = useSearchParams().get("token") ?? "";
  usePageTitle("Verify email");
  const r = useQuery({ queryKey: ["verify", token], enabled: !!token, retry: false, staleTime: Infinity, queryFn: async () => { await api("/auth/verify-email", { method: "POST", body: { token } }); return true; } });
  return (
    <>
      <AuthHeading title="Email verification" subtitle="Confirming your address." />
      {!token ? <p role="alert">This link is missing its token.</p>
        : r.isPending ? <p role="status">Verifying…</p>
        : r.isError ? <p role="alert" className="rounded-xl bg-hard-soft px-3 py-2 text-sm text-danger">{r.error.message}. Request a fresh link from your profile.</p>
        : <p role="status" className="rounded-xl bg-accent-soft px-3 py-2 text-sm">Your email is verified.</p>}
      <p className="mt-5 text-center text-sm"><Link href="/overview" className={authLink}>Continue to CodeTrack</Link></p>
    </>
  );
}
export default function VerifyEmailPage() { return <Suspense><Verify /></Suspense>; }
