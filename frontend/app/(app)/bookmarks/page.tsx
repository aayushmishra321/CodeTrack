"use client";
import { Suspense } from "react";
import { ProblemExplorer } from "@/components/app/problem-explorer";
import { PageHeader } from "@/components/ui/misc";
import { RequireAuth } from "@/lib/auth";
import { usePageTitle } from "@/lib/use-title";

export default function BookmarksPage() {
  usePageTitle("Bookmarks");
  return (
    <RequireAuth>
      <PageHeader title="Bookmarks" description="Problems you saved. Collections, notes and the mistake journal arrive in Phase 4." />
      <Suspense><ProblemExplorer forceBookmarked showCompanies emptyHint="Bookmark a problem from the Problem Bank or a company page and it will show up here." /></Suspense>
    </RequireAuth>
  );
}
