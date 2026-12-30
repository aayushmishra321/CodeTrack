"use client";
import Link from "next/link";
import { useState } from "react";
import { Award, Lock } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Card, CardBody, CardHeader } from "@/components/ui/card";
import { Meter, PageHeader } from "@/components/ui/misc";
import { Skeleton } from "@/components/ui/skeleton";
import { ErrorState } from "@/components/ui/states";
import { RequireAuth } from "@/lib/auth";
import { useGamification, useLeaderboard } from "@/lib/phase6";
import { usePageTitle } from "@/lib/use-title";
import { cn } from "@/lib/utils";

function Progress() {
  const g = useGamification();
  if (g.isLoading) return <Skeleton className="h-40" />;
  if (g.error || !g.data) return <ErrorState error={g.error} retry={() => g.refetch()} />;
  const d = g.data;
  return (
    <div className="grid gap-4 lg:grid-cols-[minmax(0,1fr)_minmax(0,1.4fr)]">
      <Card><CardHeader title="Your level" description="XP comes only from solutions the judge accepted, plus achievements. Self-reported solves earn none." />
        <CardBody>
          <div className="flex items-baseline gap-3"><span className="tnum text-4xl font-semibold">{d.level}</span><span className="text-sm text-muted-foreground">level · {d.xp} XP total · {d.weeklyXp} this week</span></div>
          <Meter className="mt-3" value={d.xpIntoLevel} max={d.xpForNextLevel} label={`${d.xpIntoLevel} of ${d.xpForNextLevel} XP to level ${d.level + 1}`} />
          <p className="mt-1 text-xs text-muted-foreground">{d.xpIntoLevel} of {d.xpForNextLevel} XP to level {d.level + 1}</p>
          <p className="mt-3 text-sm text-muted-foreground">{d.verifiedSolved} problem{d.verifiedSolved === 1 ? "" : "s"} solved with a judge-verified submission. Easy 10 XP · Medium 20 · Hard 40, once per problem.</p>
        </CardBody></Card>
      <Card><CardHeader title="Achievements" description={`${d.earned.length} of ${d.earned.length + d.locked.length} earned`} />
        <CardBody><ul className="grid gap-2 sm:grid-cols-2">
          {d.earned.map((a) => (<li key={a.code} className="flex gap-2 rounded-lg border bg-accent-soft/40 p-2.5 text-sm"><Award className="mt-0.5 size-4 shrink-0 text-accent" aria-hidden /><div><div className="font-medium">{a.name}{a.xpReward > 0 && <span className="ml-1.5 text-xs text-muted-foreground">+{a.xpReward} XP</span>}</div><div className="text-xs text-muted-foreground">{a.description}</div></div></li>))}
          {d.locked.map((a) => (<li key={a.code} className="flex gap-2 rounded-lg border p-2.5 text-sm text-muted-foreground"><Lock className="mt-0.5 size-4 shrink-0" aria-hidden /><div><div className="font-medium text-foreground/80">{a.name}<span className="sr-only"> (locked)</span>{a.xpReward > 0 && <span className="ml-1.5 text-xs">+{a.xpReward} XP</span>}</div><div className="text-xs">{a.description}</div></div></li>))}
        </ul></CardBody></Card>
    </div>
  );
}

function Board() {
  const [period, setPeriod] = useState<"WEEK" | "ALL">("WEEK");
  const q = useLeaderboard(period);
  const b = q.data;
  return (
    <Card className="mt-4"><CardHeader title="Leaderboard" description="Opt-in only. Shows display name, level and XP; never email or activity."
      action={<div role="group" aria-label="Period" className="flex rounded-md border p-0.5 text-sm">{(["WEEK", "ALL"] as const).map((p) => (
        <button key={p} onClick={() => setPeriod(p)} aria-pressed={period === p} className={cn("rounded px-3 py-1", period === p ? "bg-accent-soft font-medium text-accent" : "text-muted-foreground hover:bg-muted")}>{p === "WEEK" ? "This week" : "All time"}</button>))}</div>} />
      <CardBody>
        {b && !b.me.optedIn && <p className="mb-3 rounded-lg border bg-muted/50 p-3 text-sm">You are not on the leaderboard. <Link href="/settings" className="text-accent underline">Turn on &ldquo;Appear on the leaderboard&rdquo; in Settings</Link> to join; your display name will be visible to others. You currently have {b.me.xp} XP.</p>}
        {q.isLoading ? <Skeleton className="h-48" /> : q.error ? <ErrorState error={q.error} retry={() => q.refetch()} /> : !b || b.entries.length === 0 ? <p className="py-6 text-center text-sm text-muted-foreground">Nobody has earned XP {period === "WEEK" ? "this week" : "yet"} among people who opted in.</p> : (
          <div className="overflow-x-auto"><table className="w-full text-sm"><caption className="sr-only">Leaderboard, {period === "WEEK" ? "this week" : "all time"}</caption>
            <thead><tr className="border-b text-left text-xs uppercase text-muted-foreground"><th scope="col" className="py-2 pr-3">Rank</th><th scope="col" className="py-2 pr-3">Name</th><th scope="col" className="py-2 pr-3">Level</th><th scope="col" className="py-2 text-right">XP</th></tr></thead>
            <tbody>{b.entries.map((e) => (<tr key={e.rank} className={cn("border-b last:border-0", e.me && "bg-accent-soft/40 font-medium")}><td className="tnum py-2 pr-3">{e.rank}</td><td className="py-2 pr-3">{e.displayName}{e.me && <Badge className="ml-2 bg-accent-soft text-accent">You</Badge>}</td><td className="tnum py-2 pr-3">{e.level}</td><td className="tnum py-2 text-right">{e.xp}</td></tr>))}</tbody></table></div>)}
        {b?.me.optedIn && b.me.rank !== null && !b.entries.some((e) => e.me) && <p className="mt-3 text-sm text-muted-foreground">Your rank: {b.me.rank} · {b.me.xp} XP</p>}
      </CardBody></Card>
  );
}

export default function LeaderboardPage() {
  usePageTitle("Leaderboard");
  return (<RequireAuth><PageHeader title="Leaderboard & achievements" description="Progress that is earned from judge-verified solutions, so it means something." /><Progress /><Board /></RequireAuth>);
}
