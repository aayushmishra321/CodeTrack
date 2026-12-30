"use client";
import { Code2, Search } from "lucide-react";
import Link from "next/link";
import { useState } from "react";
import { DifficultyBadge } from "@/components/ui/badge";
import { Card, CardBody, CardHeader } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { PageHeader } from "@/components/ui/misc";
import { Skeleton } from "@/components/ui/skeleton";
import { EmptyState, ErrorState } from "@/components/ui/states";
import { RequireAuth } from "@/lib/auth";
import { useProblems } from "@/lib/hooks";
import { usePracticeList, usePracticeStatus } from "@/lib/practice";
import { usePageTitle } from "@/lib/use-title";

function Scratchpad() {
  const [q, setQ] = useState("");
  const res = useProblems({ q: q.trim() || undefined, size: 6, sort: "title" });
  return (
    <Card>
      <CardHeader title="Scratchpad for any problem" description="Open the editor for any of the 3,393 catalog problems: write and run code against your own input. These runs are never judged or marked verified." />
      <CardBody>
        <div className="relative mb-3 max-w-md"><Search className="pointer-events-none absolute left-3 top-2.5 size-4 text-muted-foreground" aria-hidden />
          <Input value={q} onChange={(e) => setQ(e.target.value)} placeholder="Search by title…" aria-label="Search problems" className="pl-9" /></div>
        {q.trim() && (res.isLoading ? <Skeleton className="h-24" /> : (res.data?.items ?? []).length === 0 ? <p className="text-sm text-muted-foreground">No problem matches.</p> : (
          <ul className="divide-y rounded-md border">{res.data!.items.map((p) => (
            <li key={p.slug}><Link href={`/workspace/${p.slug}`} className="flex items-center justify-between gap-3 px-3 py-2 text-sm hover:bg-muted"><span className="font-medium">{p.title}</span><DifficultyBadge difficulty={p.difficulty} /></Link></li>))}</ul>))}
      </CardBody>
    </Card>
  );
}

function View() {
  const list = usePracticeList();
  const status = usePracticeStatus();
  return (
    <>
      <PageHeader title="Coding Workspace" description="Write, run and submit code in the browser. Code runs in an isolated sandbox with no network and strict time and memory limits." />
      {status.data && !status.data.executionEnabled && (
        <div role="status" className="mb-4 rounded-lg border border-medium/40 bg-medium-soft px-4 py-3 text-sm">Code execution is not switched on for this server, so you can edit and save drafts but not run code. Start the sandbox with <code className="font-mono">docker compose --profile judge0 up -d</code> and set <code className="font-mono">EXECUTION_ENABLED=true</code>.</div>)}
      <div className="space-y-4">
        <Card>
          <CardHeader title="Native practice problems" description="Original problems with validated test cases. Submissions here are judged against every test, hidden ones included, and are the only results CodeTrack labels verified." />
          <CardBody>
            {list.isLoading ? <Skeleton className="h-40" /> : list.error ? <ErrorState error={list.error} retry={() => list.refetch()} /> : (list.data ?? []).length === 0 ? (
              <EmptyState title="No native problems available yet">Problems appear here after their test cases have been validated by the sandbox. If you just started the server, give it a minute.</EmptyState>) : (
              <ul className="grid gap-2 sm:grid-cols-2 lg:grid-cols-3">{list.data!.map((p) => (
                <li key={p.slug}><Link href={`/workspace/${p.slug}`} className="flex h-full items-start gap-3 rounded-lg border p-3 hover:border-accent hover:bg-muted">
                  <Code2 className="mt-0.5 size-5 shrink-0 text-accent" aria-hidden /><span className="min-w-0"><span className="block font-medium">{p.title}</span>
                    <span className="mt-1 flex items-center gap-2 text-xs text-muted-foreground"><DifficultyBadge difficulty={p.difficulty} />{p.tests} tests</span></span></Link></li>))}</ul>)}
          </CardBody>
        </Card>
        <Scratchpad />
      </div>
    </>
  );
}

export default function WorkspacePage() { usePageTitle("Coding Workspace"); return <RequireAuth><View /></RequireAuth>; }
