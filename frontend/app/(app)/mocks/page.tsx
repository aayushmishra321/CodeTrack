"use client";
import { Plus } from "lucide-react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { DifficultyBadge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardBody, CardHeader } from "@/components/ui/card";
import { Field, Input, Select } from "@/components/ui/input";
import { PageHeader } from "@/components/ui/misc";
import { Skeleton } from "@/components/ui/skeleton";
import { EmptyState, ErrorState } from "@/components/ui/states";
import { RequireAuth } from "@/lib/auth";
import { useAllCompanies } from "@/lib/hooks";
import { useAssessments, useAttempts, useCreateAssessment, useDeleteAssessment, useStartAttempt } from "@/lib/study";
import { PERIODS } from "@/lib/types";
import { usePageTitle } from "@/lib/use-title";

function CreateForm({ onDone }: { onDone: () => void }) {
  const companies = useAllCompanies();
  const create = useCreateAssessment();
  const [f, setF] = useState({ title: "", companySlug: "", period: "ALL", durationMinutes: 60, count: 3, difficulty: "MIXED", includeSolved: false });
  const set = (k: keyof typeof f) => (e: React.ChangeEvent<HTMLInputElement | HTMLSelectElement>) => setF({ ...f, [k]: e.target.type === "checkbox" ? (e.target as HTMLInputElement).checked : e.target.value });
  return (
    <Card className="mb-6"><CardHeader title="New mock assessment" description="Picks problems from the imported lists (most frequent first, then random among them). You solve them on their original pages and report the result yourself." />
      <CardBody><form className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3" onSubmit={(e) => { e.preventDefault(); create.mutate({ ...f, title: f.title || undefined, companySlug: f.companySlug || undefined, durationMinutes: Number(f.durationMinutes), count: Number(f.count) }, { onSuccess: onDone }); }}>
        <Field label="Title" htmlFor="mt" hint="Optional"><Input id="mt" value={f.title} onChange={set("title")} maxLength={200} /></Field>
        <Field label="Company" htmlFor="mc"><Select id="mc" className="w-full" value={f.companySlug} onChange={set("companySlug")}><option value="">All companies</option>{(companies.data ?? []).filter((c) => c.totalProblems > 0).map((c) => <option key={c.slug} value={c.slug}>{c.name}</option>)}</Select></Field>
        <Field label="Source time category" htmlFor="mp"><Select id="mp" className="w-full" value={f.period} onChange={set("period")}>{PERIODS.map((p) => <option key={p.id} value={p.id}>{p.label}</option>)}</Select></Field>
        <Field label="Duration (minutes)" htmlFor="md"><Input id="md" type="number" min={5} max={480} value={f.durationMinutes} onChange={set("durationMinutes")} required /></Field>
        <Field label="Number of problems" htmlFor="mn"><Input id="mn" type="number" min={1} max={10} value={f.count} onChange={set("count")} required /></Field>
        <Field label="Difficulty" htmlFor="mdif" hint="Mixed is about 20% easy, 60% medium, 20% hard"><Select id="mdif" className="w-full" value={f.difficulty} onChange={set("difficulty")}><option value="MIXED">Mixed</option><option value="EASY">Easy</option><option value="MEDIUM">Medium</option><option value="HARD">Hard</option></Select></Field>
        <label className="flex items-center gap-2 text-sm sm:col-span-2 lg:col-span-3"><input type="checkbox" checked={f.includeSolved} onChange={set("includeSolved")} />Include problems I have already solved</label>
        <div className="flex gap-2 sm:col-span-2 lg:col-span-3"><Button type="submit" variant="primary" disabled={create.isPending}>{create.isPending ? "Building…" : "Create mock"}</Button><Button type="button" variant="ghost" onClick={onDone}>Cancel</Button></div>
      </form></CardBody></Card>
  );
}

function View() {
  const router = useRouter();
  const q = useAssessments();
  const attempts = useAttempts();
  const start = useStartAttempt();
  const del = useDeleteAssessment();
  const [open, setOpen] = useState(false);
  const list = q.data ?? [];
  const active = (attempts.data ?? []).find((a) => a.status === "IN_PROGRESS");
  return (
    <>
      <PageHeader title="Mock Assessments" description="Timed sets in external mode: problems open on their original pages and the score is self-reported, never auto-graded." actions={!open && <Button variant="primary" onClick={() => setOpen(true)}><Plus />New mock</Button>} />
      {active && <div role="status" className="mb-4 flex flex-wrap items-center gap-3 rounded-lg border border-accent/40 bg-accent-soft px-4 py-3 text-sm"><span className="flex-1">You have an assessment in progress: <strong>{active.title}</strong>.</span><Button asChild size="sm" variant="primary"><Link href={`/mocks/attempts/${active.id}`}>Resume</Link></Button></div>}
      {open && <CreateForm onDone={() => setOpen(false)} />}
      {q.isLoading ? <Skeleton className="h-32" /> : q.error ? <ErrorState error={q.error} retry={() => q.refetch()} /> : list.length === 0 ? (!open && <EmptyState title="No mock assessments yet">Create one to practise under a time limit.</EmptyState>) : (
        <div className="grid gap-4 md:grid-cols-2">{list.map((a) => (
          <Card key={a.id}><CardBody className="pt-5">
            <h2 className="text-lg font-semibold">{a.title}</h2><p className="mt-1 text-sm text-muted-foreground">{a.durationMinutes} min · {a.problems.length} problem{a.problems.length === 1 ? "" : "s"} · taken {a.attempts} time{a.attempts === 1 ? "" : "s"}</p>
            <ul className="mt-3 space-y-1 text-sm">{a.problems.map((p) => <li key={p.slug} className="flex items-center justify-between gap-2"><Link href={`/problems/${p.slug}`} className="truncate hover:text-accent hover:underline">{p.title}</Link><DifficultyBadge difficulty={p.difficulty} /></li>)}</ul>
            <div className="mt-4 flex gap-2"><Button variant="primary" disabled={start.isPending || !!active} onClick={() => start.mutate(a.id, { onSuccess: (t) => router.push(`/mocks/attempts/${t.id}`) })}>Start attempt</Button>
              <Button variant="ghost" disabled={del.isPending} onClick={() => { if (window.confirm(`Delete "${a.title}" and its attempts?`)) del.mutate(a.id); }}>Delete</Button></div>
          </CardBody></Card>))}</div>)}

      <h2 className="mb-3 mt-10 text-lg font-semibold">Attempt history</h2>
      {attempts.isLoading ? <Skeleton className="h-20" /> : (attempts.data ?? []).length === 0 ? <p className="text-sm text-muted-foreground">No attempts yet.</p> : (
        <Card><CardBody className="pt-3"><table className="w-full text-sm"><thead><tr className="border-b text-left text-xs uppercase text-muted-foreground"><th className="py-2 pr-3">Assessment</th><th className="py-2 pr-3">Status</th><th className="py-2 text-right">Score<span className="sr-only"> (self-reported)</span></th></tr></thead>
          <tbody>{(attempts.data ?? []).map((a) => (
            <tr key={a.id} className="border-b align-top last:border-0">
              <td className="py-2 pr-3"><Link href={`/mocks/attempts/${a.id}`} className="font-medium hover:text-accent hover:underline">{a.title}</Link><div className="text-xs text-muted-foreground">{new Date(a.startedAt).toLocaleString(undefined, { dateStyle: "medium", timeStyle: "short" })}</div></td>
              <td className="py-2 pr-3">{a.status === "IN_PROGRESS" ? "In progress" : a.status === "EXPIRED" ? "Expired" : a.late ? "Late" : "Submitted"}</td>
              <td className="tnum whitespace-nowrap py-2 text-right">{a.status === "SUBMITTED" ? `${a.solved} / ${a.total} (${a.scorePercent}%)` : "–"}</td></tr>))}</tbody></table></CardBody></Card>)}
    </>
  );
}

export default function MocksPage() { usePageTitle("Mock Assessments"); return <RequireAuth><View /></RequireAuth>; }
