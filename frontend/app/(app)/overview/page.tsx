"use client";
import { Clock, Flame, Target, Trophy } from "lucide-react";
import Link from "next/link";
import { useMutation } from "@tanstack/react-query";
import { toast } from "sonner";
import { DifficultyDonut, Heatmap, WeeklyBars } from "@/components/app/charts";
import { StatusIcon } from "@/components/app/status-menu";
import { DifficultyBadge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardBody, CardHeader } from "@/components/ui/card";
import { Meter, PageHeader } from "@/components/ui/misc";
import { Skeleton } from "@/components/ui/skeleton";
import { EmptyState, ErrorState } from "@/components/ui/states";
import { api } from "@/lib/api";
import { RequireAuth, useAuth } from "@/lib/auth";
import { DailyCard, PlanTodayCard } from "@/components/app/today-cards";
import { useDashboard } from "@/lib/hooks";
import type { ProblemRef } from "@/lib/types";
import { usePageTitle } from "@/lib/use-title";

function Tile({ icon: I, label, value, sub, children }: { icon: typeof Flame; label: string; value: React.ReactNode; sub?: React.ReactNode; children?: React.ReactNode }) {
  return (
    <Card className="p-4">
      <div className="flex items-center gap-2 text-sm text-muted-foreground"><I className="size-4" aria-hidden />{label}</div>
      <div className="tnum mt-2 text-3xl font-semibold tracking-tight">{value}</div>
      {sub && <div className="tnum mt-0.5 text-xs text-muted-foreground">{sub}</div>}
      {children}
    </Card>
  );
}

function RefList({ items, empty }: { items: ProblemRef[]; empty: string }) {
  if (items.length === 0) return <p className="text-sm text-muted-foreground">{empty}</p>;
  return (
    <ul className="divide-y">
      {items.map((p) => (
        <li key={p.slug} className="flex items-center gap-3 py-2">
          <StatusIcon status={p.status} />
          <div className="min-w-0 flex-1"><Link href={`/problems/${p.slug}`} className="block truncate text-sm font-medium hover:text-accent hover:underline">{p.title}</Link>{p.reason && <p className="truncate text-xs text-muted-foreground">{p.reason}</p>}</div>
          <DifficultyBadge difficulty={p.difficulty} />
        </li>))}
    </ul>
  );
}

function Overview() {
  const { user, reload } = useAuth();
  const d = useDashboard();
  const resend = useMutation({ mutationFn: () => api("/users/me/resend-verification", { method: "POST" }), onSuccess: () => toast.success("If your email is unverified, a new link was sent"), onError: (e) => toast.error(e.message) });
  usePageTitle("Overview");
  if (d.isError) return <ErrorState error={d.error} retry={() => d.refetch()} />;
  if (d.isLoading || !d.data) return <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">{Array.from({ length: 4 }, (_, i) => <Skeleton key={i} className="h-28" />)}</div>;
  const x = d.data;
  const weeklyTarget = x.dailyGoal * 7;
  const fresh = x.solved.total === 0 && x.recent.length === 0;
  return (
    <>
      <PageHeader title={`Welcome back, ${user?.displayName.split(" ")[0] ?? ""}`} description={`${x.totalProblems.toLocaleString()} problems across ${x.totalCompanies} companies.`} />
      {user && !user.emailVerified && (
        <div role="status" className="mb-4 flex flex-wrap items-center gap-3 rounded-lg border bg-medium-soft px-4 py-2.5 text-sm">
          <span className="flex-1">Your email isn&apos;t verified yet.</span>
          <Button size="sm" variant="outline" onClick={() => { resend.mutate(); void reload(); }} disabled={resend.isPending}>Resend verification</Button>
        </div>)}

      {fresh && (
        <div className="mb-6"><EmptyState title="Nothing tracked yet" action={<div className="mt-2 flex gap-2"><Button asChild variant="primary"><Link href="/problems">Browse problems</Link></Button><Button asChild><Link href="/companies">Pick target companies</Link></Button></div>}>
          Mark a problem as attempted or solved and this page will fill in with your real numbers. Favourite or target a few companies to get recommendations from them.</EmptyState></div>)}

      <div className="mb-4 grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <Tile icon={Trophy} label="Solved" value={x.solved.total} sub={`of ${x.totalProblems.toLocaleString()} problems`}><Meter className="mt-3" value={x.solved.total} max={x.totalProblems} label="Overall completion" /></Tile>
        <Tile icon={Flame} label="Current streak" value={`${x.currentStreak} ${x.currentStreak === 1 ? "day" : "days"}`} sub={`Longest: ${x.longestStreak} ${x.longestStreak === 1 ? "day" : "days"}`} />
        <Tile icon={Target} label="Today's goal" value={`${x.solvedToday} / ${x.dailyGoal}`} sub={`This week: ${x.solvedLast7Days} / ${weeklyTarget}`}><Meter className="mt-3" value={Math.min(x.solvedToday, x.dailyGoal)} max={x.dailyGoal} label="Daily goal" /></Tile>
        <Tile icon={Clock} label="Interview" value={x.daysToInterview == null ? "Not set" : x.daysToInterview < 0 ? "Passed" : `${x.daysToInterview} d`} sub={x.interviewDate ? new Date(x.interviewDate + "T12:00:00").toLocaleDateString(undefined, { dateStyle: "medium" }) : <Link href="/settings" className="text-accent underline">Set interview date</Link>} />
      </div>

      <div className="mb-4 grid gap-4 lg:grid-cols-3">
        <Card><CardHeader title="Solved by difficulty" /><CardBody><DifficultyDonut {...x.solved} /></CardBody></Card>
        <Card><CardHeader title="Last 7 days" description="Recorded actions per day" /><CardBody><WeeklyBars days={x.week} /></CardBody></Card>
        <Card><CardHeader title="Other measures" /><CardBody className="space-y-3 text-sm">
          <div><div className="flex justify-between"><span className="text-muted-foreground">Average solve time</span><span className="tnum font-medium">{x.avgSolveMinutes == null ? "–" : `${x.avgSolveMinutes} min`}</span></div>
            <p className="text-xs text-muted-foreground">{x.avgSolveSamples ? `From ${x.avgSolveSamples} solved problems with time recorded.` : "Record time on a solved problem to see this."}</p></div>
          <div><div className="flex justify-between"><span className="text-muted-foreground">Accuracy</span><span className="tnum">{x.accuracy.percent == null ? "Not available" : `${x.accuracy.percent}%`}</span></div><p className="text-xs text-muted-foreground">{x.accuracy.reason}{x.accuracy.reason.endsWith(")") || x.accuracy.reason.endsWith("workspace") ? "." : ""}</p></div>
          <div><div className="flex justify-between"><span className="text-muted-foreground">Due for revision</span><span className="tnum font-medium">{x.revisionDue}</span></div><p className="text-xs text-muted-foreground">{x.revisionDue > 0 ? <Link href="/revision" className="text-accent underline">Review them now</Link> : "Solved problems come back for review on a spaced schedule."}</p></div>
        </CardBody></Card>
      </div>

      <Card className="mb-4"><CardHeader title="Activity" description="Days with at least one recorded action in the past year" /><CardBody><Heatmap days={x.heatmap} /></CardBody></Card>

      <div className="mb-4 grid gap-4 lg:grid-cols-2"><DailyCard /><PlanTodayCard /></div>

      <div className="mb-4 grid gap-4 lg:grid-cols-2">
        <Card><CardHeader title="Continue practicing" description="Attempted or needing revision" /><CardBody><RefList items={x.continuePracticing} empty="Nothing in progress. Pick something from the recommendations." /></CardBody></Card>
        <Card><CardHeader title="Recommended" description="Unsolved, ranked by source frequency score" /><CardBody><RefList items={x.recommended} empty="You have solved every problem we could recommend." /></CardBody></Card>
      </div>

      <div className="grid gap-4 lg:grid-cols-3">
        <Card><CardHeader title="Topic mastery" description="Solved / total in your most-practiced topics" /><CardBody className="space-y-3">
          {x.topicMastery.length === 0 ? <p className="text-sm text-muted-foreground">Solve a problem to see topic progress.</p> : x.topicMastery.map((t) => (
            <div key={t.slug}><div className="tnum mb-1 flex justify-between text-sm"><Link href={`/topics/${t.slug}`} className="hover:text-accent hover:underline">{t.name}</Link><span className="text-muted-foreground">{t.solved}/{t.total}</span></div><Meter value={t.solved} max={t.total} label={`${t.name} mastery`} /></div>))}
        </CardBody></Card>
        <Card><CardHeader title="Company preparation" description="Your target and favourite companies" /><CardBody className="space-y-3">
          {x.companyProgress.length === 0 ? <p className="text-sm text-muted-foreground">Star a company or set targets in your <Link href="/profile" className="text-accent underline">profile</Link>.</p> : x.companyProgress.map((c) => (
            <div key={c.slug}><div className="tnum mb-1 flex justify-between text-sm"><Link href={`/companies/${c.slug}`} className="hover:text-accent hover:underline">{c.name}{c.target && <span className="ml-1.5 rounded bg-accent-soft px-1 text-[10px] uppercase text-accent">target</span>}</Link><span className="text-muted-foreground">{c.solved}/{c.total}</span></div><Meter value={c.solved} max={c.total} label={`${c.name} preparation`} /></div>))}
        </CardBody></Card>
        <Card><CardHeader title="Recently attempted" /><CardBody><RefList items={x.recent} empty="No attempts yet." /></CardBody></Card>
      </div>
    </>
  );
}
export default function OverviewPage() { return <RequireAuth><Overview /></RequireAuth>; }
