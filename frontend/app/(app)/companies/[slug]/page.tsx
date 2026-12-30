"use client";
import { ArrowLeft } from "lucide-react";
import Link from "next/link";
import { useParams } from "next/navigation";
import { Suspense } from "react";
import { HBars } from "@/components/app/charts";
import { CompanyTile } from "@/components/app/company-tile";
import { FavoriteButton } from "@/components/app/favorite-button";
import { ProblemExplorer } from "@/components/app/problem-explorer";
import { Card, CardBody, CardHeader } from "@/components/ui/card";
import { EmptyState, ErrorState } from "@/components/ui/states";
import { Meter } from "@/components/ui/misc";
import { Skeleton } from "@/components/ui/skeleton";
import { useAuth } from "@/lib/auth";
import { ApiError } from "@/lib/api";
import { useCompany } from "@/lib/hooks";
import { PERIODS, type Period } from "@/lib/types";
import { usePageTitle } from "@/lib/use-title";
import { useUrlParams } from "@/lib/use-url-params";
import { cn } from "@/lib/utils";

function CompanyView({ slug }: { slug: string }) {
  const { state } = useAuth();
  const authed = state === "authed";
  const q = useCompany(slug);
  const { sp, update } = useUrlParams();
  const period = (sp.get("period") as Period | null) ?? "ALL";
  const view = sp.get("view") ?? "all";
  usePageTitle(q.data?.company.name);

  if (q.isLoading) return <div className="space-y-4"><Skeleton className="h-24" /><Skeleton className="h-64" /></div>;
  if (q.isError) {
    if (q.error instanceof ApiError && q.error.status === 404) return <EmptyState title="Company not found" action={<Link href="/companies" className="text-accent underline">Browse all companies</Link>}>There is no company with the address &ldquo;{slug}&rdquo; in the imported dataset.</EmptyState>;
    return <ErrorState error={q.error} retry={() => q.refetch()} />;
  }
  const { company: c, problemsByPeriod, topics } = q.data!;
  const total = c.totalProblems;
  const views = [["all", "All questions"], ...(authed ? [["unsolved", "Remaining unsolved"], ["bookmarked", "Bookmarked"]] : [])];

  return (
    <>
      <Link href="/companies" className="mb-3 inline-flex items-center gap-1 text-sm text-muted-foreground hover:text-foreground"><ArrowLeft className="size-4" />All companies</Link>
      <div className="mb-6 flex flex-wrap items-center gap-4">
        <CompanyTile name={c.name} initials={c.initials} size={56} />
        <div className="min-w-0 flex-1">
          <h1 className="flex items-center gap-2 text-2xl font-semibold tracking-tight">{c.name}<FavoriteButton slug={c.slug} name={c.name} /></h1>
          <p className="tnum text-sm text-muted-foreground">{total.toLocaleString()} unique problems in the source lists</p>
        </div>
        {authed && c.solvedCount != null && total > 0 && (
          <div className="w-56"><div className="tnum mb-1 flex justify-between text-sm"><span>Preparation</span><span>{c.solvedCount} / {total}</span></div><Meter value={c.solvedCount} max={total} label={`${c.name} preparation progress`} /></div>)}
      </div>

      {total === 0 ? (
        <EmptyState title={`No questions are listed for ${c.name}`}>The source dataset has a folder for this company, but all five of its time-category files are empty.</EmptyState>
      ) : (
        <>
          <div className="mb-6 grid gap-4 lg:grid-cols-3">
            <Card><CardHeader title="Difficulty" /><CardBody className="space-y-3">
              {([["Easy", c.difficulty.easy, "easy"], ["Medium", c.difficulty.medium, "medium"], ["Hard", c.difficulty.hard, "hard"]] as const).map(([l, n, tone]) => (
                <div key={l}><div className="tnum mb-1 flex justify-between text-sm"><span>{l}</span><span className="text-muted-foreground">{n}</span></div><Meter value={n} max={total} label={`${l} questions`} tone={tone} /></div>))}
            </CardBody></Card>
            <Card className="lg:col-span-2"><CardHeader title="Topic distribution" description="Questions per topic (a question can have several topics)" /><CardBody>
              {topics.length ? <HBars label={`Topics at ${c.name}`} data={topics.slice(0, 8).map((t) => ({ name: t.name, value: t.count }))} /> : <p className="text-sm text-muted-foreground">No topic data in the source files for this company.</p>}
            </CardBody></Card>
          </div>

          <div role="tablist" aria-label="Source time category" className="mb-3 flex gap-1 overflow-x-auto border-b">
            {PERIODS.map((p) => (
              <button key={p.id} role="tab" aria-selected={period === p.id} onClick={() => update({ period: p.id === "ALL" ? null : p.id })}
                className={cn("-mb-px whitespace-nowrap border-b-2 px-3 py-2 text-sm", period === p.id ? "border-accent font-medium text-accent" : "border-transparent text-muted-foreground hover:text-foreground")}>
                {p.label} <span className="tnum ml-1 text-xs text-muted-foreground">{problemsByPeriod[p.id] ?? 0}</span>
              </button>))}
          </div>
          <p className="mb-3 text-xs text-muted-foreground">Each tab shows the contents of that source CSV file as published. Nothing is recalculated.</p>
          {views.length > 1 && (
            <div className="mb-3 flex gap-1" role="group" aria-label="Quick views">
              {views.map(([v, l]) => <button key={v} aria-pressed={view === v} onClick={() => update({ view: v === "all" ? null : v, progress: v === "unsolved" ? "UNSOLVED" : null, bookmarked: v === "bookmarked" ? "true" : null })}
                className={cn("h-8 rounded-md border px-3 text-sm", view === v ? "border-accent bg-accent-soft text-accent" : "border-input bg-card hover:bg-muted")}>{l}</button>)}
            </div>)}
          <ProblemExplorer path={`/companies/${slug}/problems`} fixed={{ period }} emptyHint="This time category has no questions for this company." />
        </>)}
    </>
  );
}

export default function CompanyPage() {
  const { slug } = useParams<{ slug: string }>();
  return <Suspense><CompanyView slug={slug} /></Suspense>;
}
