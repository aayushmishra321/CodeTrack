"use client";
import Link from "next/link";
import { Suspense } from "react";
import { LibraryQuiz } from "@/components/app/library-quiz";
import { PageHeader } from "@/components/ui/misc";
import { Skeleton } from "@/components/ui/skeleton";
import { RequireAuth } from "@/lib/auth";
import { usePageTitle } from "@/lib/use-title";

export default function LibraryQuizPage() {
  usePageTitle("Interview quiz");
  return (
    <RequireAuth>
      <nav aria-label="Breadcrumb" className="mb-3 text-sm text-muted-foreground"><Link href="/library" className="hover:underline">Study Library</Link> <span aria-hidden>/</span> Interview quiz</nav>
      <PageHeader title="Interview quiz" description="Flashcards from the notes' interview questions. Questions you miss come back soon, the ones you know come back later." />
      <Suspense fallback={<Skeleton className="h-64" />}><LibraryQuiz /></Suspense>
    </RequireAuth>
  );
}
