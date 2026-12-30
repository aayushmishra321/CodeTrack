"use client";
import { useState } from "react";
import { ProblemLine } from "@/components/app/problem-line";
import { Button } from "@/components/ui/button";
import { Card, CardBody } from "@/components/ui/card";
import { Pagination, PageHeader } from "@/components/ui/misc";
import { Skeleton } from "@/components/ui/skeleton";
import { EmptyState, ErrorState } from "@/components/ui/states";
import { RequireAuth } from "@/lib/auth";
import { useReview, useRevisions, useRevisionSummary, useSetRevision } from "@/lib/study";
import type { Outcome } from "@/lib/types";
import { usePageTitle } from "@/lib/use-title";
import { cn } from "@/lib/utils";

const OUTCOMES: { id: Outcome; label: string; hint: string }[] = [
  { id: "AGAIN", label: "Again", hint: "Could not recall it. Back tomorrow and flagged as needing revision." },
  { id: "HARD", label: "Hard", hint: "Got there with effort. Short interval." },
  { id: "GOOD", label: "Good", hint: "Solved it comfortably. Interval roughly doubles." },
  { id: "EASY", label: "Easy", hint: "Instant. Interval roughly triples." },
];

function Tile({ label, value }: { label: string; value: number }) { return <Card><CardBody className="pt-5"><div className="text-sm text-muted-foreground">{label}</div><div className="tnum mt-1 text-2xl font-semibold">{value}</div></CardBody></Card>; }

function dueText(iso: string, overdue: boolean) {
  const d = new Date(iso);
  return overdue ? "Due now" : `Due ${d.toLocaleDateString(undefined, { dateStyle: "medium" })}`;
}

function View() {
  const [dueOnly, setDueOnly] = useState(true);
  const [page, setPage] = useState(0);
  const sum = useRevisionSummary();
  const q = useRevisions(dueOnly, page);
  const review = useReview();
  const remove = useSetRevision();
  const items = q.data?.items ?? [];
  return (
    <>
      <PageHeader title="Revision Center" description="Problems you solved come back on a spaced schedule. Reviews are self-assessed: you judge how well you recalled the solution." />
      <div className="mb-6 grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <Tile label="Due now" value={sum.data?.dueNow ?? 0} /><Tile label="Due in the next 7 days" value={sum.data?.dueNext7Days ?? 0} />
        <Tile label="In your schedule" value={sum.data?.total ?? 0} /><Tile label="Reviewed in the last 7 days" value={sum.data?.reviewedLast7Days ?? 0} />
      </div>
      <div className="mb-3 flex gap-2" role="group" aria-label="Which problems to show">
        {[true, false].map((v) => <button key={String(v)} aria-pressed={dueOnly === v} onClick={() => { setDueOnly(v); setPage(0); }}
          className={cn("rounded-md border px-3 py-1.5 text-sm font-medium", dueOnly === v ? "border-accent bg-accent-soft text-accent" : "bg-card hover:bg-muted")}>{v ? "Due now" : "All scheduled"}</button>)}
      </div>
      <Card><CardBody className="pt-2">
        {q.isLoading ? <div className="space-y-2 pt-3"><Skeleton className="h-10" /><Skeleton className="h-10" /></div> : q.error ? <ErrorState error={q.error} retry={() => q.refetch()} /> : items.length === 0 ? (
          <div className="pt-3"><EmptyState title={dueOnly ? "Nothing is due" : "Nothing scheduled yet"}>{dueOnly ? "You are caught up. Problems appear here after you mark them solved." : "Mark a problem as solved and it is scheduled for its first review automatically."}</EmptyState></div>) : (
          <ul className="divide-y">{items.map((r) => (
            <ProblemLine key={r.slug} slug={r.slug} title={r.title} difficulty={r.difficulty} status={r.status}>
              <span className={cn("text-xs", r.overdue ? "font-medium text-danger" : "text-muted-foreground")}>{dueText(r.dueAt, r.overdue)} · {r.reviewCount} review{r.reviewCount === 1 ? "" : "s"}</span>
              <div className="flex gap-1" role="group" aria-label={`Review ${r.title}`}>
                {OUTCOMES.map((o) => <Button key={o.id} size="sm" variant="outline" title={o.hint} disabled={review.isPending} onClick={() => review.mutate({ slug: r.slug, outcome: o.id })}>{o.label}<span className="sr-only"> ({o.hint})</span></Button>)}
              </div>
              <Button size="sm" variant="ghost" disabled={remove.isPending} onClick={() => remove.mutate({ slug: r.slug, on: false })} aria-label={`Remove ${r.title} from revision`}>Remove</Button>
            </ProblemLine>))}
          </ul>)}
        {q.data && q.data.total > q.data.size && <div className="pt-3"><Pagination page={page} size={q.data.size} total={q.data.total} onPage={setPage} /></div>}
      </CardBody></Card>
      <p className="mt-4 text-xs text-muted-foreground">Intervals: first review after 1-3 days (sooner if you used hints or were not confident), then they grow with each good review, up to 180 days. Marking a problem Mastered removes it from the schedule.</p>
    </>
  );
}

export default function RevisionPage() { usePageTitle("Revision Center"); return <RequireAuth><View /></RequireAuth>; }
