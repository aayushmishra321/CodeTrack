"use client";
import { ArrowLeft } from "lucide-react";
import Link from "next/link";
import { useParams } from "next/navigation";
import { Suspense } from "react";
import { ProblemExplorer } from "@/components/app/problem-explorer";
import { Card, CardBody, CardHeader } from "@/components/ui/card";
import { DifficultyBadge } from "@/components/ui/badge";
import { Meter } from "@/components/ui/misc";
import { Skeleton } from "@/components/ui/skeleton";
import { EmptyState, ErrorState } from "@/components/ui/states";
import { useAuth } from "@/lib/auth";
import { useProblems, useTopics } from "@/lib/hooks";
import { usePageTitle } from "@/lib/use-title";

export default function TopicPage() {
  const { slug } = useParams<{ slug: string }>();
  const { state } = useAuth();
  const authed = state === "authed";
  const topics = useTopics();
  const topic = topics.data?.find((t) => t.slug === slug);
  const next = useProblems({ topic: slug, progress: "UNSOLVED", sort: "frequency", desc: true, size: 5 }, "/problems");
  usePageTitle(topic?.name);

  if (topics.isLoading) return <Skeleton className="h-48" />;
  if (topics.isError) return <ErrorState error={topics.error} retry={() => topics.refetch()} />;
  if (!topic) return <EmptyState title="Topic not found" action={<Link href="/topics" className="text-accent underline">All topics</Link>} />;
  const { easy, medium, hard } = topic.difficulty;
  const pct = topic.solvedCount != null && topic.totalProblems ? Math.round((topic.solvedCount / topic.totalProblems) * 100) : null;
  return (
    <>
      <Link href="/topics" className="mb-3 inline-flex items-center gap-1 text-sm text-muted-foreground hover:text-foreground"><ArrowLeft className="size-4" />All topics</Link>
      <h1 className="mb-1 text-2xl font-semibold tracking-tight">{topic.name}</h1>
      <p className="tnum mb-6 text-sm text-muted-foreground">{topic.totalProblems.toLocaleString()} problems</p>
      <div className="mb-6 grid gap-4 lg:grid-cols-3">
        <Card><CardHeader title="Difficulty distribution" /><CardBody className="space-y-3">
          {([["Easy", easy, "easy"], ["Medium", medium, "medium"], ["Hard", hard, "hard"]] as const).map(([l, n, tone]) => (
            <div key={l}><div className="tnum mb-1 flex justify-between text-sm"><span>{l}</span><span className="text-muted-foreground">{n}</span></div><Meter value={n} max={topic.totalProblems} label={`${l} problems`} tone={tone} /></div>))}
        </CardBody></Card>
        <Card><CardHeader title="Your completion" /><CardBody>
          {topic.solvedCount != null ? <><p className="tnum text-3xl font-semibold">{pct}%</p><p className="tnum mb-2 text-sm text-muted-foreground">{topic.solvedCount} of {topic.totalProblems} solved</p><Meter value={topic.solvedCount} max={topic.totalProblems} label="Topic completion" /></>
            : <p className="text-sm text-muted-foreground"><Link href={`/login?next=/topics/${slug}`} className="text-accent underline">Sign in</Link> to see your completion for this topic.</p>}
        </CardBody></Card>
        <Card><CardHeader title="Recommended next" description="Unsolved, highest frequency score first" /><CardBody>
          {!authed ? <p className="text-sm text-muted-foreground">Sign in for personalised recommendations.</p> : next.isLoading ? <Skeleton className="h-24" /> :
            (next.data?.items.length ?? 0) === 0 ? <p className="text-sm text-muted-foreground">Nothing left to recommend: you have solved every problem in this topic.</p> : (
              <ul className="space-y-2">{next.data!.items.map((p) => <li key={p.slug} className="flex items-center gap-2 text-sm"><DifficultyBadge difficulty={p.difficulty} /><Link href={`/problems/${p.slug}`} className="min-w-0 flex-1 truncate hover:text-accent hover:underline">{p.title}</Link></li>)}</ul>)}
        </CardBody></Card>
      </div>
      <Suspense><ProblemExplorer fixed={{ topic: slug }} showCompanies showPeriod /></Suspense>
    </>
  );
}
