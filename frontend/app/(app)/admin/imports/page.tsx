"use client";
import { useState } from "react";
import { Button } from "@/components/ui/button";
import { Card, CardBody } from "@/components/ui/card";
import { Pagination } from "@/components/ui/misc";
import { Skeleton } from "@/components/ui/skeleton";
import { EmptyState, ErrorState } from "@/components/ui/states";
import { useImports, useTriggerImport } from "@/lib/phase6";
import { usePageTitle } from "@/lib/use-title";

export default function AdminImports() {
  usePageTitle("Admin · Dataset imports");
  const [page, setPage] = useState(0);
  const q = useImports(page);
  const run = useTriggerImport();
  const d = q.data;
  const running = d?.items.some((i) => i.status === "RUNNING") ?? false;
  return (
    <Card><CardBody className="pt-4">
      <div className="mb-3 flex flex-wrap items-center gap-2">
        <Button variant="primary" disabled={running || run.isPending} onClick={() => run.mutate("INCREMENTAL")}>Import changes</Button>
        <Button disabled={running || run.isPending} onClick={() => { if (window.confirm("Re-read the whole dataset? This can take a while.")) run.mutate("FULL"); }}>Full re-import</Button>
        {running && <span role="status" className="text-sm text-muted-foreground">An import is running…</span>}
      </div>
      {q.isLoading ? <Skeleton className="h-40" /> : q.error ? <ErrorState error={q.error} retry={() => q.refetch()} /> : !d || d.items.length === 0 ? <EmptyState title="No imports yet" /> : (
        <div className="overflow-x-auto"><table className="w-full text-sm"><caption className="sr-only">Dataset imports</caption>
          <thead><tr className="border-b text-left text-xs uppercase text-muted-foreground"><th scope="col" className="py-2 pr-3">#</th><th scope="col" className="py-2 pr-3">Started</th><th scope="col" className="py-2 pr-3">Mode</th><th scope="col" className="py-2 pr-3">Status</th><th scope="col" className="py-2 pr-3 text-right">Rows</th><th scope="col" className="py-2">Message</th></tr></thead>
          <tbody>{d.items.map((i) => (
            <tr key={i.id} className="border-b last:border-0"><td className="tnum py-2 pr-3">{i.id}</td>
              <td className="py-2 pr-3 whitespace-nowrap text-muted-foreground">{new Date(i.started_at).toLocaleString(undefined, { dateStyle: "medium", timeStyle: "short" })}</td>
              <td className="py-2 pr-3">{i.mode?.toLowerCase()}</td><td className="py-2 pr-3">{i.status?.toLowerCase()}</td><td className="tnum py-2 pr-3 text-right">{i.rows_imported ?? "–"}</td>
              <td className="py-2 text-muted-foreground">{i.failure_message ?? ""}</td></tr>))}</tbody></table></div>)}
      {d && d.total > d.size && <div className="pt-3"><Pagination page={page} size={d.size} total={d.total} onPage={setPage} /></div>}
    </CardBody></Card>
  );
}
