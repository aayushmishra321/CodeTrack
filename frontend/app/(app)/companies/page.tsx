"use client";
import { LayoutGrid, List, Search } from "lucide-react";
import Link from "next/link";
import { Suspense, useEffect, useState } from "react";
import { CompanyTile } from "@/components/app/company-tile";
import { FavoriteButton } from "@/components/app/favorite-button";
import { Card } from "@/components/ui/card";
import { Input, Select } from "@/components/ui/input";
import { Button } from "@/components/ui/button";
import { Meter, PageHeader, Pagination } from "@/components/ui/misc";
import { Skeleton } from "@/components/ui/skeleton";
import { EmptyState, ErrorState } from "@/components/ui/states";
import { useAuth } from "@/lib/auth";
import { useCompanies, useDatasetInfo } from "@/lib/hooks";
import type { CompanyCard } from "@/lib/types";
import { useLocalStorage } from "@/lib/use-local-storage";
import { usePageTitle } from "@/lib/use-title";
import { useUrlParams } from "@/lib/use-url-params";

const SIZE = 24;

function Stat({ card }: { card: CompanyCard }) {
  const { easy, medium, hard } = card.difficulty;
  return (
    <span className="tnum flex gap-2 text-xs">
      <span className="text-easy" title="Easy">{easy}E</span><span className="text-medium" title="Medium">{medium}M</span><span className="text-hard" title="Hard">{hard}H</span>
    </span>
  );
}

function Companies() {
  const { state } = useAuth();
  const authed = state === "authed";
  const { sp, update } = useUrlParams();
  const [view, setView] = useLocalStorage("ct-company-view", "grid");
  const urlQ = sp.get("q") ?? "";
  const [text, setText] = useState(urlQ);
  useEffect(() => { if (text === urlQ) return; const t = setTimeout(() => update({ q: text || null }), 300); return () => clearTimeout(t); }, [text, urlQ, update]);
  const sort = sp.get("sort") ?? "name", desc = sp.get("desc") === "true", page = Number(sp.get("page") ?? 0) || 0;
  const res = useCompanies({ q: urlQ || undefined, sort, desc, page, size: SIZE });
  const info = useDatasetInfo();
  const items = res.data?.items ?? [];

  return (
    <>
      <PageHeader title="Companies" description={info.data ? `${info.data.companies} companies, created from the folders in the source dataset.` : undefined} />
      <div className="mb-4 flex flex-wrap items-center gap-2">
        <div className="relative min-w-52 flex-1 sm:max-w-xs">
          <Search className="pointer-events-none absolute left-2.5 top-2.5 size-4 text-muted-foreground" aria-hidden />
          <Input value={text} onChange={(e) => setText(e.target.value)} placeholder="Search companies…" aria-label="Search companies" className="pl-8" />
        </div>
        <Select aria-label="Sort companies" value={sort} onChange={(e) => update({ sort: e.target.value === "name" ? null : e.target.value, desc: e.target.value === "name" ? null : "true" })}>
          <option value="name">Sort: Name</option><option value="problems">Sort: Number of questions</option><option value="frequency">Sort: Avg frequency score</option>
          {authed && <option value="progress">Sort: My progress</option>}
        </Select>
        <Button variant="outline" onClick={() => update({ desc: String(!desc) })}>{desc ? <><span aria-hidden>↓</span> Desc</> : <><span aria-hidden>↑</span> Asc</>}<span className="sr-only">{desc ? ", sorted descending; activate to sort ascending" : ", sorted ascending; activate to sort descending"}</span></Button>
        <div className="ml-auto flex gap-1" role="group" aria-label="View">
          <Button size="icon" variant={view === "grid" ? "soft" : "outline"} aria-pressed={view === "grid"} aria-label="Grid view" onClick={() => setView("grid")}><LayoutGrid /></Button>
          <Button size="icon" variant={view === "list" ? "soft" : "outline"} aria-pressed={view === "list"} aria-label="List view" onClick={() => setView("list")}><List /></Button>
        </div>
      </div>

      {res.isError ? <ErrorState error={res.error} retry={() => res.refetch()} /> :
        res.isLoading ? <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-3">{Array.from({ length: 9 }, (_, i) => <Skeleton key={i} className="h-32" />)}</div> :
        items.length === 0 ? <EmptyState title="No companies match your search">Try a shorter name.</EmptyState> :
        view === "grid" ? (
          <ul className="grid gap-3 sm:grid-cols-2 xl:grid-cols-3">
            {items.map((c) => (
              <li key={c.slug}>
                <Card className="relative h-full transition-colors hover:border-accent">
                  <div className="flex items-start gap-3 p-4">
                    <CompanyTile name={c.name} initials={c.initials} />
                    <div className="min-w-0 flex-1">
                      <Link href={`/companies/${c.slug}`} className="block truncate font-semibold after:absolute after:inset-0 hover:text-accent">{c.name}</Link>
                      <p className="tnum text-sm text-muted-foreground">{c.totalProblems === 0 ? "No questions listed" : `${c.totalProblems.toLocaleString()} problems`}</p>
                    </div>
                    <div className="relative z-10"><FavoriteButton slug={c.slug} name={c.name} /></div>
                  </div>
                  <div className="px-4 pb-4"><Stat card={c} />
                    {authed && c.solvedCount != null && <div className="mt-2"><Meter value={c.solvedCount} max={c.totalProblems} label={`${c.name} progress`} /><p className="tnum mt-1 text-xs text-muted-foreground">{c.solvedCount} / {c.totalProblems} solved</p></div>}
                  </div>
                </Card>
              </li>))}
          </ul>
        ) : (
          <Card><ul className="divide-y">
            {items.map((c) => (
              <li key={c.slug} className="flex items-center gap-3 px-4 py-2.5">
                <CompanyTile name={c.name} initials={c.initials} size={32} />
                <Link href={`/companies/${c.slug}`} className="min-w-0 flex-1 truncate font-medium hover:text-accent hover:underline">{c.name}</Link>
                <Stat card={c} />
                <span className="tnum w-24 text-right text-sm text-muted-foreground">{c.totalProblems.toLocaleString()} problems</span>
                {authed && c.solvedCount != null && <span className="tnum hidden w-20 text-right text-sm sm:block">{c.solvedCount} solved</span>}
                <FavoriteButton slug={c.slug} name={c.name} />
              </li>))}
          </ul></Card>)}
      {res.data && res.data.total > SIZE && <div className="mt-4"><Pagination page={res.data.page} size={res.data.size} total={res.data.total} onPage={(p) => update({ page: p === 0 ? null : String(p) }, true)} /></div>}
    </>
  );
}
export default function CompaniesPage() { usePageTitle("Companies"); return <Suspense><Companies /></Suspense>; }
