"use client";
import { Search } from "lucide-react";
import Link from "next/link";
import { useMemo, useState } from "react";
import { Card } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Meter, PageHeader } from "@/components/ui/misc";
import { Skeleton } from "@/components/ui/skeleton";
import { EmptyState, ErrorState } from "@/components/ui/states";
import { useTopics } from "@/lib/hooks";
import { usePageTitle } from "@/lib/use-title";

export default function TopicsPage() {
  usePageTitle("DSA Topics");
  const t = useTopics();
  const [q, setQ] = useState("");
  const list = useMemo(() => (t.data ?? []).filter((x) => x.name.toLowerCase().includes(q.trim().toLowerCase())), [t.data, q]);
  return (
    <>
      <PageHeader title="DSA Topics" description={t.data ? `${t.data.length} topics, taken from the Topics column of the source lists. Questions can belong to several topics.` : undefined} />
      <div className="relative mb-4 max-w-xs"><Search className="pointer-events-none absolute left-2.5 top-2.5 size-4 text-muted-foreground" aria-hidden /><Input value={q} onChange={(e) => setQ(e.target.value)} placeholder="Filter topics…" aria-label="Filter topics" className="pl-8" /></div>
      {t.isError ? <ErrorState error={t.error} retry={() => t.refetch()} /> : t.isLoading ? <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">{Array.from({ length: 9 }, (_, i) => <Skeleton key={i} className="h-24" />)}</div> :
        list.length === 0 ? <EmptyState title="No topics match" /> : (
          <ul className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
            {list.map((x) => (
              <li key={x.slug}><Card className="relative h-full p-4 transition-colors hover:border-accent">
                <Link href={`/topics/${x.slug}`} className="font-semibold after:absolute after:inset-0 hover:text-accent">{x.name}</Link>
                <p className="tnum mt-0.5 text-sm text-muted-foreground">{x.totalProblems.toLocaleString()} problems</p>
                {x.solvedCount != null && <div className="mt-3"><Meter value={x.solvedCount} max={x.totalProblems} label={`${x.name} completion`} /><p className="tnum mt-1 text-xs text-muted-foreground">{x.solvedCount} solved</p></div>}
              </Card></li>))}
          </ul>)}
    </>
  );
}
