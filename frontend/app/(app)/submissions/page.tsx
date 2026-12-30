"use client";
import Link from "next/link";
import { useState } from "react";
import { Card, CardBody } from "@/components/ui/card";
import { Pagination, PageHeader } from "@/components/ui/misc";
import { Select } from "@/components/ui/input";
import { Skeleton } from "@/components/ui/skeleton";
import { EmptyState, ErrorState } from "@/components/ui/states";
import { RequireAuth } from "@/lib/auth";
import { useActivity } from "@/lib/study";
import { LANGS, STATUS_LABEL, useJudged } from "@/lib/practice";
import { Badge } from "@/components/ui/badge";
import { usePageTitle } from "@/lib/use-title";

const TYPES = [["", "All activity"], ["SOLVED_MANUAL", "Marked solved"], ["STATUS_CHANGE", "Status changes"], ["ATTEMPT", "Attempts"], ["REVISION", "Reviews"], ["UPDATE", "Detail updates"]];

function Judged() {
  const q = useJudged(undefined, 25);
  const rows = q.data ?? [];
  return (
    <Card className="mb-6"><CardBody className="pt-4">
      <h2 className="mb-1 font-semibold">Judged submissions</h2>
      <p className="mb-3 text-sm text-muted-foreground">Code run against every validated test in the sandbox. These are the only results CodeTrack labels verified.</p>
      {q.isLoading ? <Skeleton className="h-24" /> : q.error ? <ErrorState error={q.error} retry={() => q.refetch()} /> : rows.length === 0 ? (
        <EmptyState title="No judged submissions yet">Open a native problem in the <Link href="/workspace" className="text-accent underline">Coding Workspace</Link> and press Submit.</EmptyState>) : (
        <div className="overflow-x-auto"><table className="w-full text-sm"><thead><tr className="border-b text-left text-xs uppercase text-muted-foreground"><th className="py-2 pr-3">When</th><th className="py-2 pr-3">Problem</th><th className="py-2 pr-3">Result</th><th className="py-2 pr-3">Tests</th><th className="py-2 pr-3">Language</th><th className="py-2">Runtime</th></tr></thead>
          <tbody>{rows.map((r) => (
            <tr key={r.id} className="border-b last:border-0">
              <td className="py-2 pr-3 whitespace-nowrap text-muted-foreground">{new Date(r.createdAt).toLocaleString(undefined, { dateStyle: "medium", timeStyle: "short" })}</td>
              <td className="py-2 pr-3"><Link href={`/workspace/${r.problemSlug}`} className="font-medium hover:text-accent hover:underline">{r.problemTitle}</Link></td>
              <td className="py-2 pr-3"><span className={r.status === "ACCEPTED" ? "font-medium text-easy" : "font-medium text-danger"}>{STATUS_LABEL[r.status]}</span> <Badge className="bg-accent-soft text-accent">Verified</Badge></td>
              <td className="tnum py-2 pr-3">{r.testsPassed}/{r.testsTotal}</td>
              <td className="py-2 pr-3">{LANGS.find((l) => l.id === r.language)?.label}</td>
              <td className="tnum py-2 text-muted-foreground">{r.status === "ACCEPTED" && r.runtimeMs != null ? `${r.runtimeMs} ms` : "–"}</td></tr>))}</tbody></table></div>)}
    </CardBody></Card>
  );
}

function View() {
  const [type, setType] = useState("");
  const [page, setPage] = useState(0);
  const q = useActivity(type, page);
  const items = q.data?.items ?? [];
  return (
    <>
      <PageHeader title="Submissions" description="Judged code submissions from the workspace, then your activity log. Marking a problem solved yourself is self-reported and never shown as verified." />
      <Judged />
      <div className="mb-3"><Select aria-label="Activity type" value={type} onChange={(e) => { setType(e.target.value); setPage(0); }}>{TYPES.map(([v, l]) => <option key={v} value={v}>{l}</option>)}</Select></div>
      <Card><CardBody className="pt-3">
        {q.isLoading ? <Skeleton className="h-40" /> : q.error ? <ErrorState error={q.error} retry={() => q.refetch()} /> : items.length === 0 ? (
          <EmptyState title="No activity yet">Mark a problem as attempted or solved and it will be logged here. Judged code submissions arrive with the coding workspace.</EmptyState>) : (
          <div className="overflow-x-auto"><table className="w-full text-sm"><thead><tr className="border-b text-left text-xs uppercase text-muted-foreground"><th className="py-2 pr-3">When</th><th className="py-2 pr-3">What</th><th className="py-2 pr-3">Problem</th><th className="py-2">Verification</th></tr></thead>
            <tbody>{items.map((a, i) => (
              <tr key={`${a.occurredAt}-${i}`} className="border-b last:border-0">
                <td className="py-2 pr-3 whitespace-nowrap text-muted-foreground">{new Date(a.occurredAt).toLocaleString(undefined, { dateStyle: "medium", timeStyle: "short" })}</td>
                <td className="py-2 pr-3">{a.label}</td>
                <td className="py-2 pr-3">{a.slug ? <Link href={`/problems/${a.slug}`} className="font-medium hover:text-accent hover:underline">{a.title}</Link> : "–"}</td>
                <td className="py-2 text-muted-foreground">{a.verified ? "Verified" : "Not verified"}</td></tr>))}</tbody></table></div>)}
        {q.data && q.data.total > q.data.size && <div className="pt-3"><Pagination page={page} size={q.data.size} total={q.data.total} onPage={setPage} /></div>}
      </CardBody></Card>
    </>
  );
}

export default function SubmissionsPage() { usePageTitle("Submissions"); return <RequireAuth><View /></RequireAuth>; }
