"use client";
import { ArrowLeft } from "lucide-react";
import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import { ProblemLine } from "@/components/app/problem-line";
import { Button } from "@/components/ui/button";
import { Card, CardBody } from "@/components/ui/card";
import { Meter } from "@/components/ui/misc";
import { Skeleton } from "@/components/ui/skeleton";
import { ErrorState } from "@/components/ui/states";
import { ApiError } from "@/lib/api";
import { RequireAuth } from "@/lib/auth";
import { usePlan, usePlanAction } from "@/lib/study";
import type { PlanTask } from "@/lib/types";
import { usePageTitle } from "@/lib/use-title";
import { cn } from "@/lib/utils";

const TAG: Record<PlanTask["status"], string> = { DONE: "text-easy", MISSED: "text-danger", RESCHEDULED: "text-medium", PENDING: "text-muted-foreground" };
const LABEL: Record<PlanTask["status"], string> = { DONE: "Done", MISSED: "Missed", RESCHEDULED: "Rescheduled", PENDING: "Pending" };

function View({ id }: { id: string }) {
  const router = useRouter();
  const q = usePlan(id);
  const act = usePlanAction(id);
  usePageTitle(q.data?.plan.name);
  if (q.isLoading) return <Skeleton className="h-64" />;
  if (q.error) return (q.error instanceof ApiError && q.error.status === 404) ? <ErrorState error={new Error("This plan does not exist or is not yours.")} /> : <ErrorState error={q.error} retry={() => q.refetch()} />;
  const { plan, tasks, basis } = q.data!;
  const byDate = new Map<string, PlanTask[]>();
  tasks.forEach((t) => byDate.set(t.scheduledDate, [...(byDate.get(t.scheduledDate) ?? []), t]));
  return (
    <>
      <Link href="/plans" className="mb-3 inline-flex items-center gap-1 text-sm text-muted-foreground hover:text-foreground"><ArrowLeft className="size-4" aria-hidden />All plans</Link>
      <div className="mb-6 flex flex-wrap items-end justify-between gap-3">
        <div><h1 className="text-2xl font-semibold tracking-tight">{plan.name}</h1>
          <p className="mt-1 text-sm text-muted-foreground">{plan.companyName ?? "All companies"} · {plan.dailyQuestions}/day · {plan.skillLevel.toLowerCase()} · starts {new Date(plan.startDate + "T12:00:00").toLocaleDateString(undefined, { dateStyle: "medium" })}</p></div>
        <div className="flex gap-2">
          {plan.stats.missed > 0 && <Button variant="primary" disabled={act.isPending} onClick={() => act.mutate("reschedule")}>Reschedule from today</Button>}
          <Button variant="danger" disabled={act.isPending} onClick={() => { if (window.confirm(`Delete "${plan.name}"? Your progress on the problems is not affected.`)) act.mutate("delete", { onSuccess: () => router.push("/plans") }); }}>Delete</Button>
        </div>
      </div>
      <Card className="mb-6"><CardBody className="pt-5"><Meter value={plan.stats.done} max={Math.max(plan.stats.total, 1)} label="Plan progress" />
        <p className="tnum mt-2 text-sm">{plan.stats.done} of {plan.stats.total} done{plan.stats.missed > 0 && <span className="ml-2 font-medium text-danger">{plan.stats.missed} missed</span>}</p>
        <p className="mt-2 text-xs text-muted-foreground">{basis}</p></CardBody></Card>
      <div className="space-y-4">{[...byDate.entries()].map(([date, list]) => (
        <Card key={date}><CardBody className="pt-4"><h2 className="text-sm font-semibold">{new Date(date + "T12:00:00").toLocaleDateString(undefined, { weekday: "long", month: "short", day: "numeric", year: "numeric" })}</h2>
          <ul className="divide-y">{list.map((t) => <ProblemLine key={t.id} slug={t.slug} title={t.title} difficulty={t.difficulty} status={t.progress}><span className={cn("text-xs font-medium", TAG[t.status])}>{LABEL[t.status]}</span></ProblemLine>)}</ul></CardBody></Card>))}</div>
    </>
  );
}

export default function PlanPage() { const { id } = useParams<{ id: string }>(); return <RequireAuth><View id={id} /></RequireAuth>; }
