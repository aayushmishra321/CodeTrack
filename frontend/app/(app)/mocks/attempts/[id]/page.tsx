"use client";
import { ArrowLeft } from "lucide-react";
import Link from "next/link";
import { useParams } from "next/navigation";
import { useEffect, useState } from "react";
import { DifficultyBadge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardBody } from "@/components/ui/card";
import { Input, Select } from "@/components/ui/input";
import { Skeleton } from "@/components/ui/skeleton";
import { ErrorState } from "@/components/ui/states";
import { RequireAuth } from "@/lib/auth";
import { useAttempt, useSubmitAttempt } from "@/lib/study";
import type { MockAttempt, MockResult } from "@/lib/types";
import { usePageTitle } from "@/lib/use-title";
import { cn } from "@/lib/utils";

const fmt = (s: number) => `${Math.floor(s / 3600) > 0 ? Math.floor(s / 3600) + ":" : ""}${String(Math.floor((s % 3600) / 60)).padStart(2, "0")}:${String(s % 60).padStart(2, "0")}`;

/** Counts down from the server's secondsLeft (not the browser clock) so a wrong local clock cannot change the deadline. */
function Countdown({ secondsLeft, fetchedAt }: { secondsLeft: number; fetchedAt: number }) {
  const [now, setNow] = useState(fetchedAt);
  useEffect(() => { const t = setInterval(() => setNow(Date.now()), 1000); return () => clearInterval(t); }, []);
  const left = Math.max(0, secondsLeft - Math.floor((now - fetchedAt) / 1000));
  return (
    <div className="text-right"><div className={cn("tnum text-3xl font-semibold", left === 0 && "text-danger", left > 0 && left <= 300 && "text-medium")} role="timer" aria-label="Time remaining">{fmt(left)}</div>
      {left === 0 && <p className="text-sm text-danger">Time is up. You can still submit; it will be marked late.</p>}</div>
  );
}

function Form({ a, id }: { a: MockAttempt; id: string }) {
  const submit = useSubmitAttempt(id);
  const [res, setRes] = useState<Record<string, MockResult>>(() => Object.fromEntries(a.problems.map((p) => [p.slug, { slug: p.slug, outcome: "UNSOLVED" as const, minutes: null }])));
  const [update, setUpdate] = useState(true);
  return (
    <form onSubmit={(e) => { e.preventDefault(); submit.mutate({ results: Object.values(res), updateProgress: update }); }} className="space-y-4">
      {a.problems.map((p) => (
        <Card key={p.slug}><CardBody className="flex flex-wrap items-center gap-3 pt-5">
          <Link href={`/problems/${p.slug}`} className="min-w-0 flex-1 basis-48 text-lg font-medium hover:text-accent hover:underline">{p.title}</Link><DifficultyBadge difficulty={p.difficulty} />
          <label className="text-sm"><span className="sr-only">Outcome for {p.title}</span>
            <Select value={res[p.slug].outcome} onChange={(e) => setRes({ ...res, [p.slug]: { ...res[p.slug], outcome: e.target.value as MockResult["outcome"] } })}><option value="UNSOLVED">Not solved</option><option value="PARTIAL">Partly solved</option><option value="SOLVED">Solved</option></Select></label>
          <label className="text-sm"><span className="sr-only">Minutes spent on {p.title}</span>
            <Input type="number" min={0} max={480} placeholder="Minutes" className="w-28" value={res[p.slug].minutes ?? ""} onChange={(e) => setRes({ ...res, [p.slug]: { ...res[p.slug], minutes: e.target.value === "" ? null : Number(e.target.value) } })} /></label>
        </CardBody></Card>))}
      <label className="flex items-center gap-2 text-sm"><input type="checkbox" checked={update} onChange={(e) => setUpdate(e.target.checked)} />Update my problem progress from these results (solved problems are marked solved, the rest attempted)</label>
      <Button type="submit" variant="primary" disabled={submit.isPending}>{submit.isPending ? "Submitting…" : "Submit results"}</Button>
      <p className="text-xs text-muted-foreground">Open each problem from its page, solve it on the original site, then record what happened. Your score is self-reported and not verified.</p>
    </form>
  );
}

function View({ id }: { id: string }) {
  const q = useAttempt(id);
  usePageTitle(q.data?.title);
  if (q.isLoading) return <Skeleton className="h-64" />;
  if (q.error) return <ErrorState error={q.error} retry={() => q.refetch()} />;
  const a = q.data!;
  return (
    <>
      <Link href="/mocks" className="mb-3 inline-flex items-center gap-1 text-sm text-muted-foreground hover:text-foreground"><ArrowLeft className="size-4" aria-hidden />All mock assessments</Link>
      <div className="mb-6 flex flex-wrap items-start justify-between gap-3"><div><h1 className="text-2xl font-semibold tracking-tight">{a.title}</h1>
        <p className="mt-1 text-sm text-muted-foreground">Started {new Date(a.startedAt).toLocaleString(undefined, { dateStyle: "medium", timeStyle: "short" })}</p></div>
        {a.status === "IN_PROGRESS" && <Countdown secondsLeft={a.secondsLeft} fetchedAt={q.dataUpdatedAt} />}</div>
      {a.status === "IN_PROGRESS" ? <Form key={a.id} a={a} id={id} /> : a.status === "EXPIRED" ? <ErrorState error={new Error("This attempt expired without being submitted (more than 24 hours after its end).")} /> : (
        <Card><CardBody className="pt-5">
          <p className="text-3xl font-semibold tnum">{a.solved} / {a.total} <span className="text-lg font-normal text-muted-foreground">({a.scorePercent}%)</span></p>
          {a.late && <p className="mt-1 text-sm text-medium">Submitted after the time limit.</p>}
          <ul className="mt-4 divide-y">{a.problems.map((p) => { const r = a.results.find((x) => x.slug === p.slug); return (
            <li key={p.slug} className="flex flex-wrap items-center gap-3 py-2.5 text-sm"><Link href={`/problems/${p.slug}`} className="min-w-0 flex-1 truncate font-medium hover:text-accent hover:underline">{p.title}</Link>
              <DifficultyBadge difficulty={p.difficulty} /><span className={cn("w-24 text-right font-medium", r?.outcome === "SOLVED" ? "text-easy" : "text-muted-foreground")}>{r?.outcome === "SOLVED" ? "Solved" : r?.outcome === "PARTIAL" ? "Partly solved" : "Not solved"}</span>
              <span className="tnum w-20 text-right text-muted-foreground">{r?.minutes != null ? `${r.minutes} min` : "–"}</span></li>); })}</ul>
          {a.note && <p className="mt-4 text-xs text-muted-foreground">{a.note}</p>}
        </CardBody></Card>)}
    </>
  );
}

export default function AttemptPage() { const { id } = useParams<{ id: string }>(); return <RequireAuth><View id={id} /></RequireAuth>; }
