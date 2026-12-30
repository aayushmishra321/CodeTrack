"use client";
import Link from "next/link";
import { Heatmap, HBars, WeeklyTrend } from "@/components/app/charts";
import { Card, CardBody, CardHeader } from "@/components/ui/card";
import { Meter, PageHeader } from "@/components/ui/misc";
import { Skeleton } from "@/components/ui/skeleton";
import { EmptyState, ErrorState } from "@/components/ui/states";
import { RequireAuth } from "@/lib/auth";
import { useAnalytics } from "@/lib/study";
import { usePageTitle } from "@/lib/use-title";

function Tile({ label, value, sub }: { label: string; value: React.ReactNode; sub?: React.ReactNode }) {
  return <Card><CardBody className="pt-5"><div className="text-sm text-muted-foreground">{label}</div><div className="tnum mt-1 text-2xl font-semibold">{value}</div>{sub && <div className="mt-1 text-xs text-muted-foreground">{sub}</div>}</CardBody></Card>;
}
const hours = (s: number) => (s < 3600 ? `${Math.round(s / 60)} min` : `${(s / 3600).toFixed(1)} h`);

function View() {
  const q = useAnalytics();
  if (q.isLoading) return <Skeleton className="h-96" />;
  if (q.error) return <ErrorState error={q.error} retry={() => q.refetch()} />;
  const a = q.data!;
  const empty = a.totals.solved + a.totals.attempted + a.totals.needsRevision === 0;
  return (
    <>
      <PageHeader title="Analytics" description="Counts and averages computed from your own tracked data. Nothing is estimated, predicted or compared with other users." />
      {empty && <div className="mb-6"><EmptyState title="Nothing to analyse yet">Track a few problems and these charts fill in with your real numbers.</EmptyState></div>}
      <div className="mb-6 grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <Tile label="Solved" value={a.totals.solved} sub={`${a.totals.mastered} mastered · ${a.totals.needsRevision} need revision`} />
        <Tile label="Attempted, not solved" value={a.totals.attempted} />
        <Tile label="Time recorded" value={hours(a.totals.timeSpentSeconds)} sub="Total of the time you logged on problems" />
        <Tile label="Average solve time" value={a.totals.avgSolveMinutes == null ? "–" : `${a.totals.avgSolveMinutes} min`} sub={a.totals.avgSolveSamples ? `Across ${a.totals.avgSolveSamples} solved problems with time logged` : "Log time on a solved problem to see this"} />
      </div>

      <div className="mb-4 grid gap-4 lg:grid-cols-2">
        <Card><CardHeader title="Solved per week" description={`Last 12 weeks, ${a.timeZone} time`} /><CardBody><WeeklyTrend weeks={a.weekly} /></CardBody></Card>
        <Card><CardHeader title="Solved by difficulty" description="Of all problems in the catalog" /><CardBody className="space-y-4">{a.byDifficulty.map((d) => (
          <div key={d.difficulty}><div className="tnum mb-1 flex justify-between text-sm"><span>{d.difficulty[0] + d.difficulty.slice(1).toLowerCase()}</span><span className="text-muted-foreground">{d.solved} / {d.total.toLocaleString()}</span></div>
            <Meter value={d.solved} max={Math.max(d.total, 1)} label={`${d.difficulty.toLowerCase()} solved`} tone={d.difficulty.toLowerCase() as "easy" | "medium" | "hard"} /></div>))}</CardBody></Card>
      </div>

      <Card className="mb-4"><CardHeader title="Activity" description="Days with at least one recorded action in the past year" /><CardBody><Heatmap days={a.activity.map((d) => ({ date: d.date, active: d.actions }))} /></CardBody></Card>

      <div className="mb-4 grid gap-4 lg:grid-cols-2">
        <Card><CardHeader title="Topics you have started" description="Solved of all problems in each topic" /><CardBody className="space-y-3">
          {a.topics.length === 0 ? <p className="text-sm text-muted-foreground">No topics yet.</p> : a.topics.slice(0, 12).map((t) => (
            <div key={t.slug}><div className="tnum mb-1 flex justify-between text-sm"><Link href={`/topics/${t.slug}`} className="hover:text-accent hover:underline">{t.name}</Link><span className="text-muted-foreground">{t.solved} solved · {t.started} started · {t.total} total</span></div><Meter value={t.solved} max={t.total} label={`${t.name} solved`} /></div>))}</CardBody></Card>
        <Card><CardHeader title="Topics to revisit" description="Based on your own results" /><CardBody className="space-y-3">
          {a.weakTopics.length === 0 ? <p className="text-sm text-muted-foreground">No topic has enough history yet to call it weak. A topic needs at least 3 started problems, with some unsolved or flagged for revision.</p> : a.weakTopics.map((t) => (
            <div key={t.slug} className="text-sm"><Link href={`/topics/${t.slug}`} className="font-medium hover:text-accent hover:underline">{t.name}</Link><span className="ml-2 text-muted-foreground">{t.solved - t.needsRevision} of {t.started} started are solved and settled</span></div>))}
          <p className="text-xs text-muted-foreground">{a.weakTopicDefinition}</p></CardBody></Card>
      </div>

      <div className="mb-4 grid gap-4 lg:grid-cols-3">
        <Card><CardHeader title="Company coverage" description="Solved in each company's list" /><CardBody>{a.companies.length === 0 ? <p className="text-sm text-muted-foreground">Solve problems to see which companies&apos; lists you cover.</p> :
          <HBars label="Solved per company" data={a.companies.map((c) => ({ name: c.name, value: c.solved }))} />}</CardBody></Card>
        <Card><CardHeader title="Confidence on solved problems" description="Your own 1-5 rating" /><CardBody>{a.confidence.every((c) => c.count === 0) ? <p className="text-sm text-muted-foreground">Rate your confidence on a solved problem to see this.</p> :
          <HBars label="Confidence ratings" data={a.confidence.map((c) => ({ name: `Rated ${c.label}`, value: c.count }))} />}</CardBody></Card>
        <Card><CardHeader title="Languages, revision and mocks" /><CardBody className="space-y-3 text-sm">
          <div><div className="text-muted-foreground">Languages used on solved problems</div><div>{a.languages.length === 0 ? "–" : a.languages.map((l) => `${l.label} (${l.count})`).join(", ")}</div></div>
          <div><div className="text-muted-foreground">Revision</div><div>{a.revision.scheduled} scheduled · {a.revision.dueNow} due now · {a.revision.reviewsLast30Days} reviews in 30 days</div></div>
          <div><div className="text-muted-foreground">Mock assessments (self-reported)</div><div>{a.mocks.submitted === 0 ? "None submitted" : `${a.mocks.submitted} submitted · average score ${a.mocks.avgSelfReportedScorePercent}%`}</div></div>
        </CardBody></Card>
      </div>
    </>
  );
}

export default function AnalyticsPage() { usePageTitle("Analytics"); return <RequireAuth><View /></RequireAuth>; }
