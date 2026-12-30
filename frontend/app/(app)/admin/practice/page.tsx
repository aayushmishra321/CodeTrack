"use client";
import Link from "next/link";
import { Card, CardBody } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { EmptyState, ErrorState } from "@/components/ui/states";
import { useAdminPractice } from "@/lib/phase6";
import { usePageTitle } from "@/lib/use-title";

export default function AdminPractice() {
  usePageTitle("Admin · Native problems");
  const q = useAdminPractice();
  return (
    <Card><CardBody className="pt-4">
      <p className="mb-3 text-sm text-muted-foreground">Original problems with sandbox-judged tests. A test only counts after the reference solution reproduces its expected output. Editing and re-validating is done through the admin API (<code className="rounded bg-muted px-1">PUT /api/admin/practice/&#123;slug&#125;</code>).</p>
      {q.isLoading ? <Skeleton className="h-40" /> : q.error ? <ErrorState error={q.error} retry={() => q.refetch()} /> : !q.data || q.data.length === 0 ? <EmptyState title="No native problems" /> : (
        <div className="overflow-x-auto"><table className="w-full text-sm"><caption className="sr-only">Native problems</caption>
          <thead><tr className="border-b text-left text-xs uppercase text-muted-foreground"><th scope="col" className="py-2 pr-3">Problem</th><th scope="col" className="py-2 pr-3">Difficulty</th><th scope="col" className="py-2 pr-3 text-right">Validated tests</th><th scope="col" className="py-2 pr-3">Reference</th><th scope="col" className="py-2 pr-3 text-right">Submissions</th><th scope="col" className="py-2 text-right">Accepted</th></tr></thead>
          <tbody>{q.data.map((p) => (
            <tr key={p.slug} className="border-b last:border-0">
              <td className="py-2 pr-3"><Link href={`/workspace/${p.slug}`} className="font-medium hover:text-accent hover:underline">{p.title}</Link></td>
              <td className="py-2 pr-3">{p.difficulty.toLowerCase()}</td>
              <td className="tnum py-2 pr-3 text-right"><span className={p.validated === p.tests ? "" : "font-medium text-danger"}>{p.validated}/{p.tests}</span></td>
              <td className="py-2 pr-3">{p.hasReference ? "Yes" : <span className="text-danger">Missing</span>}</td>
              <td className="tnum py-2 pr-3 text-right">{p.submissions}</td><td className="tnum py-2 text-right">{p.accepted}</td></tr>))}</tbody></table></div>)}
    </CardBody></Card>
  );
}
