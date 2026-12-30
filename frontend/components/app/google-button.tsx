"use client";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { safeNext, useAuth0Status } from "@/lib/auth0";

function GoogleG() {
  return (
    <svg viewBox="0 0 48 48" aria-hidden className="size-5">
      <path fill="#EA4335" d="M24 9.5c3.5 0 6.6 1.2 9.1 3.6l6.8-6.8C35.8 2.4 30.3 0 24 0 14.6 0 6.5 5.4 2.6 13.2l7.9 6.1C12.4 13.6 17.7 9.5 24 9.5z" />
      <path fill="#4285F4" d="M46.1 24.5c0-1.6-.1-3.1-.4-4.5H24v9h12.4c-.5 2.9-2.2 5.3-4.6 6.9l7.1 5.5c4.2-3.9 6.7-9.6 6.7-16.9z" />
      <path fill="#FBBC05" d="M10.5 28.7c-.5-1.4-.8-2.9-.8-4.7s.3-3.2.8-4.7l-7.9-6.1C.9 16.4 0 20.1 0 24s.9 7.6 2.6 10.8l7.9-6.1z" />
      <path fill="#34A853" d="M24 48c6.5 0 11.9-2.1 15.9-5.8l-7.1-5.5c-2 1.3-4.500 2.2-8.8 2.2-6.300 0-11.600-4.100-13.500-9.800l-7.900 6.100C6.500 42.600 14.600 48 24 48z" />
    </svg>
  );
}

/** "Continue with Google": a full-page navigation to the backend, which redirects to Auth0 Universal Login. Shown disabled when the server has no Auth0 settings. */
export function GoogleButton({ next, label = "Continue with Google" }: { next?: string | null; label?: string }) {
  const status = useAuth0Status();
  if (status.isLoading) return <Skeleton className="h-11 w-full rounded-xl" />;
  if (!status.data?.enabled) {
    return (
      <div>
        <Button variant="outline" className="h-11 w-full rounded-xl text-sm font-semibold" disabled aria-describedby="google-off"><GoogleG />{label}</Button>
        <p id="google-off" className="mt-1.5 text-xs text-muted-foreground">Google sign-in isn&apos;t set up on this server.</p>
      </div>
    );
  }
  return (
    <Button asChild variant="outline" className="h-11 w-full rounded-xl border-2 text-sm font-semibold shadow-sm transition hover:border-blue-400 hover:bg-card hover:shadow-md">
      <a href={`/api/auth/auth0/login?next=${encodeURIComponent(safeNext(next))}`}><GoogleG />{label}</a>
    </Button>
  );
}

export function OrDivider() {
  return <div className="my-5 flex items-center gap-3 text-xs text-muted-foreground" role="separator"><span className="h-px flex-1 bg-border" />or<span className="h-px flex-1 bg-border" /></div>;
}
