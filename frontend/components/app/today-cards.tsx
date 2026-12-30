"use client";
import { Flame, ListChecks } from "lucide-react";
import Link from "next/link";
import { DifficultyBadge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardBody, CardHeader } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { ErrorState } from "@/components/ui/states";
import { useDaily, usePlansToday } from "@/lib/study";

export function DailyCard() {
  const q = useDaily();
  return (
    <Card><CardHeader title="Daily challenge" description="One problem a day, picked from problems you have not solved" action={<Flame className="size-4 text-muted-foreground" aria-hidden />} /><CardBody>
      {q.isLoading ? <Skeleton className="h-16 w-full" /> : q.error ? <ErrorState error={q.error} retry={() => q.refetch()} /> : !q.data?.problem ? <p className="text-sm text-muted-foreground">{q.data?.note}</p> : (
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div><Link href={`/problems/${q.data.problem.slug}`} className="font-medium hover:text-accent hover:underline">{q.data.problem.title}</Link>
            <div className="mt-1 flex items-center gap-2"><DifficultyBadge difficulty={q.data.problem.difficulty} />{q.data.completed && <span className="text-sm font-medium text-easy">Done today</span>}</div></div>
          <Button asChild size="sm" variant={q.data.completed ? "outline" : "primary"}><Link href="/daily">{q.data.completed ? "View" : "Open challenge"}</Link></Button>
        </div>)}
    </CardBody></Card>
  );
}

export function PlanTodayCard() {
  const q = usePlansToday();
  const items = q.data ?? [];
  return (
    <Card><CardHeader title="Study plan: due today" description="Tasks scheduled for today or overdue" action={<ListChecks className="size-4 text-muted-foreground" aria-hidden />} /><CardBody>
      {q.isLoading ? <Skeleton className="h-16 w-full" /> : q.error ? <ErrorState error={q.error} retry={() => q.refetch()} /> : items.length === 0 ? (
        <p className="text-sm text-muted-foreground">Nothing is due. <Link href="/plans" className="text-accent underline">Create or open a study plan</Link> to schedule problems.</p>) : (
        <ul className="divide-y">{items.slice(0, 5).map((t) => (
          <li key={`${t.planId}-${t.slug}`} className="flex items-center justify-between gap-3 py-2 text-sm">
            <Link href={`/problems/${t.slug}`} className="min-w-0 flex-1 truncate font-medium hover:text-accent hover:underline">{t.title}</Link>
            {t.overdue && <span className="text-xs font-medium text-danger">Overdue</span>}<DifficultyBadge difficulty={t.difficulty} />
          </li>))}
          {items.length > 5 && <li className="pt-2 text-sm"><Link href="/plans" className="text-accent underline">{items.length - 5} more in your plans</Link></li>}
        </ul>)}
    </CardBody></Card>
  );
}
