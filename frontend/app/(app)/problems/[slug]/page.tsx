"use client";
import { ArrowLeft, Code2, ExternalLink, Play } from "lucide-react";
import Link from "next/link";
import { useParams } from "next/navigation";
import { useState } from "react";
import { BookmarkButton } from "@/components/app/bookmark-button";
import { ProblemExtras } from "@/components/app/problem-extras";
import { StatusMenu } from "@/components/app/status-menu";
import { Badge, DifficultyBadge, StatusBadge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardBody, CardHeader } from "@/components/ui/card";
import { Checkbox } from "@/components/ui/misc";
import { Field, Input, Select } from "@/components/ui/input";
import { Skeleton } from "@/components/ui/skeleton";
import { EmptyState, ErrorState } from "@/components/ui/states";
import { ApiError } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import { useBookmarkSlugs, useProblem, useProgress, useRecordAttempt, useUpdateProgress } from "@/lib/hooks";
import { usePractice } from "@/lib/practice";
import { PERIODS, type Progress } from "@/lib/types";
import { usePageTitle } from "@/lib/use-title";

const fmt = (s?: string) => (s ? new Date(s).toLocaleString() : "–");
const dur = (sec: number) => (sec < 60 ? `${sec}s` : sec < 3600 ? `${Math.round(sec / 60)} min` : `${(sec / 3600).toFixed(1)} h`);

function ProgressPanel({ slug, title }: { slug: string; title: string }) {
  const p = useProgress(slug, true);
  const save = useUpdateProgress();
  const attempt = useRecordAttempt();
  if (p.isLoading) return <Skeleton className="h-64" />;
  if (p.isError) return <ErrorState error={p.error} retry={() => p.refetch()} />;
  return <ProgressForm key={p.dataUpdatedAt} title={title} p={p.data!} save={(body) => save.mutate({ slug, body })} saving={save.isPending}
    attempt={(minutes, language) => attempt.mutate({ slug, seconds: minutes ? Math.round(minutes * 60) : undefined, language })} attempting={attempt.isPending} />;
}

function ProgressForm({ title, p, save, saving, attempt, attempting }: { title: string; p: Progress; save: (b: Record<string, unknown>) => void; saving: boolean; attempt: (m: number | undefined, l: string | undefined) => void; attempting: boolean }) {
  const [conf, setConf] = useState(String(p.confidence ?? ""));
  const [lang, setLang] = useState(p.language ?? "");
  const [tc, setTc] = useState(p.timeComplexity ?? "");
  const [sc, setSc] = useState(p.spaceComplexity ?? "");
  const [hints, setHints] = useState(p.usedHints);
  const [minutes, setMinutes] = useState("");
  const min = minutes === "" ? undefined : Number(minutes);
  return (
    <Card>
      <CardHeader title="Your progress" description="Saved once per problem and shown on every company and topic page. Self-reported, not judge-verified." action={<StatusBadge status={p.status} />} />
      <CardBody className="space-y-4">
        <dl className="tnum grid grid-cols-2 gap-x-4 gap-y-1 text-sm sm:grid-cols-4">
          <div><dt className="text-xs text-muted-foreground">Attempts</dt><dd>{p.attemptCount}</dd></div>
          <div><dt className="text-xs text-muted-foreground">Time spent</dt><dd>{p.timeSpentSeconds ? dur(p.timeSpentSeconds) : "–"}</dd></div>
          <div><dt className="text-xs text-muted-foreground">First attempt</dt><dd>{fmt(p.firstAttemptedAt)}</dd></div>
          <div><dt className="text-xs text-muted-foreground">Solved</dt><dd>{fmt(p.solvedAt)}</dd></div>
        </dl>
        <div className="grid gap-3 sm:grid-cols-2">
          <Field label="Confidence" htmlFor="conf"><Select id="conf" className="w-full" value={conf} onChange={(e) => setConf(e.target.value)}><option value="">Not rated</option>{[1, 2, 3, 4, 5].map((n) => <option key={n} value={n}>{n} - {["shaky", "unsure", "okay", "good", "solid"][n - 1]}</option>)}</Select></Field>
          <Field label="Language" htmlFor="lang"><Select id="lang" className="w-full" value={lang} onChange={(e) => setLang(e.target.value)}><option value="">Not set</option><option value="java">Java</option><option value="python">Python</option><option value="cpp">C++</option><option value="javascript">JavaScript</option></Select></Field>
          <Field label="Time complexity" htmlFor="tc"><Input id="tc" value={tc} onChange={(e) => setTc(e.target.value)} placeholder="e.g. O(n log n)" maxLength={40} /></Field>
          <Field label="Space complexity" htmlFor="sc"><Input id="sc" value={sc} onChange={(e) => setSc(e.target.value)} placeholder="e.g. O(n)" maxLength={40} /></Field>
        </div>
        <label className="flex items-center gap-2 text-sm"><Checkbox checked={hints} onCheckedChange={(v) => setHints(v === true)} />I used hints or looked at the editorial</label>
        <div className="flex flex-wrap items-center gap-2">
          <Button variant="primary" disabled={saving} onClick={() => save({ confidence: conf ? Number(conf) : undefined, language: lang || undefined, timeComplexity: tc || undefined, spaceComplexity: sc || undefined, usedHints: hints })}>Save details</Button>
          <span className="mx-1 h-6 w-px bg-border" aria-hidden />
          <Input type="number" min={0} max={1440} value={minutes} onChange={(e) => setMinutes(e.target.value)} placeholder="Minutes" aria-label="Minutes spent on this attempt" className="w-24" />
          <Button disabled={attempting || (min !== undefined && !(min >= 0 && min <= 1440))} onClick={() => { attempt(min, lang || undefined); setMinutes(""); }}><Play />Record attempt</Button>
        </div>
        <p className="text-xs text-muted-foreground">Recording an attempt marks a not-started problem as &ldquo;Attempted&rdquo; and adds the minutes to your time spent. Change the status from the menu at the top of the page.</p>
        <span className="sr-only">{title}</span>
      </CardBody>
    </Card>
  );
}

function PracticeCard({ slug, authed }: { slug: string; authed: boolean }) {
  const pr = usePractice(slug);
  const native = pr.data?.available === true;
  return (
    <Card><CardHeader title="Practice" description={native ? "Native problem: judged against validated tests" : "Catalog problem: statement lives on the original site"} /><CardBody className="space-y-3 text-sm text-muted-foreground">
      {native ? <p><strong className="text-foreground">Native practice:</strong> this problem has an original statement and {pr.data?.totalTests} validated tests. Submissions are judged in a sandbox and are the only results labelled verified.</p>
        : <><p><strong className="text-foreground">External practice:</strong> solve it on the original site using the button above, then record your result here. That result stays self-reported.</p>
          <p>You can still open the editor as a scratchpad to run code on your own input; those runs are never judged.</p></>}
      {authed ? <Button asChild variant={native ? "primary" : "outline"}><Link href={`/workspace/${slug}`}><Code2 />{native ? "Solve in the workspace" : "Open scratchpad"}</Link></Button>
        : <p><Link href={`/login?next=/workspace/${slug}`} className="font-medium text-accent underline">Sign in</Link> to use the coding workspace.</p>}
    </CardBody></Card>
  );
}

export default function ProblemPage() {
  const { slug } = useParams<{ slug: string }>();
  const { state } = useAuth();
  const authed = state === "authed";
  const q = useProblem(slug);
  const prog = useProgress(slug, authed);
  const bookmarks = useBookmarkSlugs(authed);
  usePageTitle(q.data?.title);

  if (q.isLoading) return <div className="space-y-4"><Skeleton className="h-16" /><Skeleton className="h-64" /></div>;
  if (q.isError) {
    if (q.error instanceof ApiError && q.error.status === 404) return <EmptyState title="Problem not found" action={<Link href="/problems" className="text-accent underline">Back to the Problem Bank</Link>}>No imported problem has the address &ldquo;{slug}&rdquo;.</EmptyState>;
    return <ErrorState error={q.error} retry={() => q.refetch()} />;
  }
  const p = q.data!;
  const companies = [...p.companies].sort((a, b) => (b.frequencyByPeriod.ALL ?? 0) - (a.frequencyByPeriod.ALL ?? 0));
  return (
    <>
      <Link href="/problems" className="mb-3 inline-flex items-center gap-1 text-sm text-muted-foreground hover:text-foreground"><ArrowLeft className="size-4" />Problem Bank</Link>
      <div className="mb-6 flex flex-wrap items-start gap-3">
        <div className="min-w-0 flex-1">
          <h1 className="text-2xl font-semibold tracking-tight">{p.title}</h1>
          <div className="mt-2 flex flex-wrap items-center gap-2"><DifficultyBadge difficulty={p.difficulty} />{p.topics.map((t) => <Link key={t.slug} href={`/topics/${t.slug}`}><Badge className="hover:bg-accent-soft hover:text-accent">{t.name}</Badge></Link>)}</div>
        </div>
        <div className="flex items-center gap-1">
          {authed && <StatusMenu slug={slug} title={p.title} status={prog.data?.status} />}
          {authed && <BookmarkButton slug={slug} title={p.title} on={bookmarks.data?.includes(slug)} />}
          <Button asChild variant="primary"><a href={p.url} target="_blank" rel="noopener noreferrer">Open on LeetCode<ExternalLink /></a></Button>
        </div>
      </div>

      <div className="grid gap-4 lg:grid-cols-5">
        <div className="space-y-4 lg:col-span-3">
          {authed ? <ProgressPanel slug={slug} title={p.title} /> : (
            <Card><CardBody className="py-6 text-sm"><Link href={`/login?next=/problems/${slug}`} className="font-medium text-accent underline">Sign in</Link> to track your status, notes on complexity, and attempts for this problem.</CardBody></Card>)}
          {authed && <ProblemExtras slug={slug} title={p.title} progress={prog.data} />}
          <PracticeCard slug={slug} authed={authed} />
        </div>
        <Card className="lg:col-span-2">
          <CardHeader title={`Listed by ${companies.length} ${companies.length === 1 ? "company" : "companies"}`} description="Frequency score per source time category (relative, not a count)" />
          <CardBody className="max-h-[32rem] overflow-auto">
            <table className="w-full text-sm">
              <thead><tr className="text-left text-xs text-muted-foreground"><th className="pb-1 font-medium">Company</th>{PERIODS.map((x) => <th key={x.id} className="pb-1 text-right font-medium" title={x.label}>{({ THIRTY_DAYS: "30d", THREE_MONTHS: "3m", SIX_MONTHS: "6m", MORE_THAN_SIX_MONTHS: ">6m", ALL: "All" } as const)[x.id]}</th>)}</tr></thead>
              <tbody>{companies.map((c) => (
                <tr key={c.companySlug} className="border-t"><td className="py-1.5 pr-2"><Link href={`/companies/${c.companySlug}`} className="hover:text-accent hover:underline">{c.company}</Link></td>
                  {PERIODS.map((x) => <td key={x.id} className="tnum py-1.5 text-right text-muted-foreground">{c.frequencyByPeriod[x.id]?.toFixed(0) ?? "–"}</td>)}</tr>))}</tbody>
            </table>
          </CardBody>
        </Card>
      </div>
    </>
  );
}
