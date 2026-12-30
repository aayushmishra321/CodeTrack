"use client";
import Link from "next/link";
import { Suspense } from "react";
import { LibraryAsk } from "@/components/app/library-ask";
import { PageHeader } from "@/components/ui/misc";
import { Skeleton } from "@/components/ui/skeleton";
import { RequireAuth } from "@/lib/auth";
import { usePageTitle } from "@/lib/use-title";

export default function AskLibraryPage() {
  usePageTitle("Ask the library");
  return (
    <RequireAuth>
      <nav aria-label="Breadcrumb" className="mb-3 text-sm text-muted-foreground"><Link href="/library" className="hover:underline">Study Library</Link> <span aria-hidden>/</span> Ask the library</nav>
      <PageHeader title="Ask the library" description="Questions answered from the 420 study notes, with sources. English, Hinglish and Hindi both work." />
      <Suspense fallback={<Skeleton className="h-64" />}><LibraryAsk /></Suspense>
    </RequireAuth>
  );
}
