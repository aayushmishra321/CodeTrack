"use client";
import { Check, Flame } from "lucide-react";
import Link from "next/link";
import { StatusMenu } from "@/components/app/status-menu";
import { DifficultyBadge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardBody, CardHeader } from "@/components/ui/card";
import { PageHeader } from "@/components/ui/misc";
import { Skeleton } from "@/components/ui/skeleton";
import { EmptyState, ErrorState } from "@/components/ui/states";
import { RequireAuth } from "@/lib/auth";
import { useDaily } from "@/lib/study";
import { usePageTitle } from "@/lib/use-title";
import { cn } from "@/lib/utils";

function View() {
  const q = useDaily();
  const d = q.data;
  return (
    <>
      <PageHeader title="Daily Challenge" description="One unsolved problem per day, chosen from your target or favourite companies if you have set any." />
      {q.isLoading ? <Skeleton className="h-40" /> : q.error ? <ErrorState error={q.error} retry={() => q.refetch()} /> : !d ? null : (
        <div className="grid gap-4 lg:grid-cols-3">
          <Card className="lg:col-span-2"><CardHeader title={new Date(d.date + "T12:00:00").toLocaleDateString(undefined, { dateStyle: "full" })} action={d.completed ? <span className="inline-flex items-center gap-1 text-sm font-medium text-easy"><Check className="size-4" aria-hidden />Completed</span> : undefined} />
            <CardBody className="space-y-4">
              {!d.problem ? <EmptyState title="Nothing to suggest">{d.note}</EmptyState> : (<>
                <div className="flex flex-wrap items-center gap-3"><StatusMenu slug={d.problem.slug} title={d.problem.title} status={d.problem.status} />
                  <Link href={`/problems/${d.problem.slug}`} className="text-xl font-semibold hover:text-accent hover:underline">{d.problem.title}</Link><DifficultyBadge difficulty={d.problem.difficulty} /></div>
                <p className="text-sm text-muted-foreground">{d.reason}</p>
                <div className="flex flex-wrap gap-2"><Button asChild variant="primary"><Link href={`/problems/${d.problem.slug}`}>Open problem</Link></Button></div>
                <p className="text-xs text-muted-foreground">The problem page links to the original statement. Solve it there, then set its status to Solved. The challenge completes automatically when you do. That is self-reported.</p>
              </>)}
            </CardBody></Card>
          <Card><CardHeader title="Last 14 days" description={`${d.completedDays} challenge${d.completedDays === 1 ? "" : "s"} completed in total`} action={<Flame className="size-4 text-muted-foreground" aria-hidden />} />
            <CardBody>{d.recent.length === 0 ? <p className="text-sm text-muted-foreground">Your history will appear here.</p> : (
              <ul className="space-y-1.5 text-sm">{d.recent.map((r) => (
                <li key={r.date} className="flex justify-between"><span>{new Date(r.date + "T12:00:00").toLocaleDateString(undefined, { dateStyle: "medium" })}</span>
                  <span className={cn(r.completed ? "font-medium text-easy" : "text-muted-foreground")}>{r.completed ? "Completed" : "Not completed"}</span></li>))}</ul>)}</CardBody></Card>
        </div>)}
    </>
  );
}

export default function DailyPage() { usePageTitle("Daily Challenge"); return <RequireAuth><View /></RequireAuth>; }
