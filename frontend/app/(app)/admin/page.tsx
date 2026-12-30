"use client";
import { Card, CardBody, CardHeader } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { ErrorState } from "@/components/ui/states";
import { useAdminOverview } from "@/lib/phase6";
import { usePageTitle } from "@/lib/use-title";

function Stat({ label, value, hint }: { label: string; value: React.ReactNode; hint?: string }) {
  return (<div className="rounded-lg border p-3"><div className="text-xs text-muted-foreground">{label}</div><div className="tnum mt-0.5 text-2xl font-semibold">{value}</div>{hint && <div className="text-xs text-muted-foreground">{hint}</div>}</div>);
}
const onOff = (b: boolean) => <span className={b ? "font-medium text-easy" : "font-medium text-muted-foreground"}>{b ? "Enabled" : "Not configured"}</span>;

export default function AdminOverview() {
  usePageTitle("Admin");
  const q = useAdminOverview();
  if (q.isLoading) return <Skeleton className="h-48" />;
  if (q.error || !q.data) return <ErrorState error={q.error} retry={() => q.refetch()} />;
  const o = q.data;
  const subs = Object.entries(o.judgedSubmissionsLast24h);
  return (
    <div className="space-y-4">
      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
        <Stat label="Users" value={o.users.total} hint={`${o.users.enabled} enabled · ${o.users.admins} admin`} />
        <Stat label="New in 7 days" value={o.users.signupsLast7Days} hint={`${o.users.emailVerified} verified overall`} />
        <Stat label="Active in 7 days" value={o.users.activeLast7Days} />
        <Stat label="AI requests today" value={o.aiRequestsToday} />
        <Stat label="Catalog" value={o.catalog.problems} hint={`problems · ${o.catalog.companies} companies`} />
        <Stat label="Native problems" value={o.nativeProblems} hint="with validated tests" />
      </div>
      <div className="grid gap-4 lg:grid-cols-3">
        <Card><CardHeader title="Services" /><CardBody><dl className="space-y-1.5 text-sm"><div className="flex justify-between"><dt>Code execution (Judge0)</dt><dd>{onOff(o.services.codeExecution)}</dd></div><div className="flex justify-between"><dt>AI mentor (Gemini)</dt><dd>{onOff(o.services.aiMentor)}</dd></div></dl></CardBody></Card>
        <Card><CardHeader title="Judged submissions, last 24 h" /><CardBody>{subs.length === 0 ? <p className="text-sm text-muted-foreground">None.</p> : <ul className="space-y-1 text-sm">{subs.map(([k, v]) => <li key={k} className="flex justify-between"><span>{k.replaceAll("_", " ").toLowerCase()}</span><span className="tnum">{v}</span></li>)}</ul>}</CardBody></Card>
        <Card><CardHeader title="Latest dataset import" /><CardBody>{!o.lastImport ? <p className="text-sm text-muted-foreground">No import has run.</p> : (
          <p className="text-sm">#{o.lastImport.id} · {o.lastImport.mode.toLowerCase()} · <strong>{o.lastImport.status.toLowerCase()}</strong><br /><span className="text-muted-foreground">{new Date(o.lastImport.startedAt).toLocaleString()} · {o.lastImport.rowsImported} rows{o.lastImport.failureMessage ? ` · ${o.lastImport.failureMessage}` : ""}</span></p>)}</CardBody></Card>
      </div>
    </div>
  );
}
