"use client";
import { useState } from "react";
import { Card, CardBody } from "@/components/ui/card";
import { Select } from "@/components/ui/input";
import { Pagination } from "@/components/ui/misc";
import { Skeleton } from "@/components/ui/skeleton";
import { EmptyState, ErrorState } from "@/components/ui/states";
import { useAdminAudit } from "@/lib/phase6";
import { usePageTitle } from "@/lib/use-title";

const ACTIONS = [["", "All actions"], ["USER_UPDATED", "User updated"], ["PATCH /api/admin/users/{id}", "User API call"], ["PUT /api/admin/practice/{slug}", "Native problem edited"], ["POST /api/admin/imports", "Import started"], ["POST /api/admin/practice/{slug}/validate", "Tests validated"]];

export default function AdminAudit() {
  usePageTitle("Admin · Audit log");
  const [action, setAction] = useState("");
  const [page, setPage] = useState(0);
  const q = useAdminAudit(action, page);
  const d = q.data;
  return (
    <Card><CardBody className="pt-4">
      <div className="mb-3 flex items-center gap-3"><Select aria-label="Filter by action" value={action} onChange={(e) => { setAction(e.target.value); setPage(0); }}>{ACTIONS.map(([v, l]) => <option key={v} value={v}>{l}</option>)}</Select><p className="text-xs text-muted-foreground">Append-only. Request bodies and secrets are never stored.</p></div>
      {q.isLoading ? <Skeleton className="h-48" /> : q.error ? <ErrorState error={q.error} retry={() => q.refetch()} /> : !d || d.items.length === 0 ? <EmptyState title="Nothing recorded">Administrative changes will appear here.</EmptyState> : (
        <div className="overflow-x-auto"><table className="w-full text-sm"><caption className="sr-only">Audit log</caption>
          <thead><tr className="border-b text-left text-xs uppercase text-muted-foreground"><th scope="col" className="py-2 pr-3">When</th><th scope="col" className="py-2 pr-3">Who</th><th scope="col" className="py-2 pr-3">Action</th><th scope="col" className="py-2 pr-3">Target</th><th scope="col" className="py-2">Details</th></tr></thead>
          <tbody>{d.items.map((a) => (
            <tr key={a.id} className="border-b align-top last:border-0">
              <td className="py-2 pr-3 whitespace-nowrap text-muted-foreground">{new Date(a.at).toLocaleString(undefined, { dateStyle: "medium", timeStyle: "short" })}</td>
              <td className="py-2 pr-3">{a.actorEmail ?? "system"}</td>
              <td className="py-2 pr-3 font-mono text-xs">{a.action}</td>
              <td className="py-2 pr-3 text-muted-foreground">{[a.entityType, a.entityId].filter(Boolean).join(" ") || "–"}</td>
              <td className="max-w-xs break-words py-2 font-mono text-xs text-muted-foreground">{a.details ?? "–"}</td></tr>))}</tbody></table></div>)}
      {d && d.total > d.size && <div className="pt-3"><Pagination page={page} size={d.size} total={d.total} onPage={setPage} /></div>}
    </CardBody></Card>
  );
}
