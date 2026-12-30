"use client";
import { Bookmark, Dices, Search, X } from "lucide-react";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { toast } from "sonner";
import * as Dropdown from "@radix-ui/react-dropdown-menu";
import { Button } from "@/components/ui/button";
import { Input, Select } from "@/components/ui/input";
import { MultiSelect } from "@/components/ui/multi-select";
import { Pagination } from "@/components/ui/misc";
import { EmptyState, ErrorState } from "@/components/ui/states";
import { api } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import { useAllCompanies, useBulkBookmark, useBulkStatus, useProblems, useTopics } from "@/lib/hooks";
import { PERIODS, STATUSES, type Page, type ProblemRow, type Status } from "@/lib/types";
import { useUrlParams } from "@/lib/use-url-params";
import { cn } from "@/lib/utils";
import { ProblemTable } from "./problem-table";

const PAGE_SIZE = 25;
const DIFFS = ["EASY", "MEDIUM", "HARD"] as const;
const SORTS = [["frequency", "Frequency score"], ["title", "Title"], ["difficulty", "Difficulty"], ["companies", "Companies listing it"]] as const;
const PROGRESS = [["", "Any progress"], ["UNSOLVED", "Unsolved"], ["SOLVED", "Solved"], ["ATTEMPTED", "Attempted"], ["NEEDS_REVISION", "Needs revision"], ["MASTERED", "Mastered"], ["NOT_STARTED", "Not started"]] as const;

/**
 * One explorer for the Problem Bank, company pages and topic pages. `path` and `fixed` scope it (e.g. a single company or topic);
 * the rest of the state is in the URL.
 */
export function ProblemExplorer({ path = "/problems", fixed = {}, showCompanies = false, showPeriod = false, showTopics = true, forceBookmarked = false, emptyHint }: {
  path?: string; fixed?: Record<string, string | undefined>; showCompanies?: boolean; showPeriod?: boolean; showTopics?: boolean; forceBookmarked?: boolean; emptyHint?: React.ReactNode;
}) {
  const { state } = useAuth();
  const authed = state === "authed";
  const router = useRouter();
  const { sp, update } = useUrlParams();
  const topics = useTopics();
  const companies = useAllCompanies();
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const bulkStatus = useBulkStatus();
  const bulkBookmark = useBulkBookmark();

  const urlQ = sp.get("q") ?? "";
  const [text, setText] = useState(urlQ);
  useEffect(() => { // debounce typing into the URL
    if (text === urlQ) return;
    const t = setTimeout(() => update({ q: text || null }), 300);
    return () => clearTimeout(t);
  }, [text, urlQ, update]);

  const difficulty = sp.getAll("difficulty"), topic = sp.getAll("topic"), company = sp.getAll("company");
  const progress = sp.get("progress") ?? "", bookmarked = forceBookmarked || sp.get("bookmarked") === "true";
  const sort = sp.get("sort") ?? "frequency", desc = sp.get("desc") ? sp.get("desc") === "true" : sort === "frequency" || sort === "companies";
  const page = Math.max(0, Number(sp.get("page") ?? 0) || 0);
  const period = fixed.period ?? sp.get("period") ?? "";

  const fixedTopic = fixed.topic;
  const dKey = difficulty.join(), tKey = topic.join(), cKey = company.join();
  const query = {
    q: urlQ || undefined, difficulty: dKey ? dKey.split(",") : [], topic: fixedTopic ? [fixedTopic] : tKey ? tKey.split(",") : [], company: showCompanies && cKey ? cKey.split(",") : undefined, period: period || undefined,
    progress: authed && progress ? progress : undefined, bookmarked: authed && bookmarked ? true : undefined, sort, desc, page, size: PAGE_SIZE,
  };

  const res = useProblems(query, path);
  const rows = res.data?.items ?? [];
  const filtersActive = !!(urlQ || difficulty.length || topic.length || company.length || progress || (bookmarked && !forceBookmarked) || (showPeriod && period));

  const random = async () => {
    try {
      const r = await api<Page<ProblemRow>>(path, { query: { ...query, sort: "random", page: 0, size: 1 } });
      if (r.items[0]) router.push(`/problems/${r.items[0].slug}`); else toast.info("No problems match the current filters");
    } catch (e) { toast.error(e instanceof Error ? e.message : "Couldn't pick a random problem"); }
  };
  const toggleSel = (slug: string, on: boolean) => setSelected((s) => { const n = new Set(s); if (on) n.add(slug); else n.delete(slug); return n; });
  const allOnPage = rows.length > 0 && rows.every((r) => selected.has(r.slug));
  const chip = (on: boolean) => cn("h-9 rounded-md border px-3 text-sm font-medium", on ? "border-accent bg-accent-soft text-accent" : "border-input bg-card hover:bg-muted");

  return (
    <section aria-label="Problems" className="space-y-3">
      <div className="flex flex-wrap items-center gap-2">
        <div className="relative min-w-52 flex-1 sm:max-w-xs">
          <Search className="pointer-events-none absolute left-2.5 top-2.5 size-4 text-muted-foreground" aria-hidden />
          <Input value={text} onChange={(e) => setText(e.target.value)} placeholder="Search titles…" aria-label="Search problem titles" className="pl-8" />
        </div>
        <div role="group" aria-label="Difficulty" className="flex gap-1">
          {DIFFS.map((d) => <button key={d} aria-pressed={difficulty.includes(d)} className={chip(difficulty.includes(d))}
            onClick={() => update({ difficulty: difficulty.includes(d) ? difficulty.filter((x) => x !== d) : [...difficulty, d] })}>{d[0] + d.slice(1).toLowerCase()}</button>)}
        </div>
        {showTopics && !fixed.topic && <MultiSelect label="Topics" loading={topics.isLoading} value={topic} onChange={(v) => update({ topic: v })}
          options={(topics.data ?? []).map((t) => ({ value: t.slug, label: t.name, hint: String(t.totalProblems) }))} />}
        {showCompanies && <MultiSelect label="Companies" loading={companies.isLoading} value={company} onChange={(v) => update({ company: v })}
          options={(companies.data ?? []).map((c) => ({ value: c.slug, label: c.name, hint: String(c.totalProblems) }))} />}
        {showPeriod && <Select aria-label="Time category" value={period} onChange={(e) => update({ period: e.target.value || null })}>
          <option value="">Any time category</option>{PERIODS.map((p) => <option key={p.id} value={p.id}>{p.label}</option>)}</Select>}
        {authed && <Select aria-label="Progress" value={progress} onChange={(e) => update({ progress: e.target.value || null })}>{PROGRESS.map(([v, l]) => <option key={v} value={v}>{l}</option>)}</Select>}
        {authed && !forceBookmarked && <button aria-pressed={bookmarked} className={chip(bookmarked)} onClick={() => update({ bookmarked: bookmarked ? null : "true" })}><Bookmark className="mr-1 inline size-3.5" aria-hidden />Bookmarked</button>}
        <div className="ml-auto flex flex-wrap items-center gap-2">
          <Select aria-label="Sort by" value={sort} onChange={(e) => update({ sort: e.target.value, desc: null })}>{SORTS.map(([v, l]) => <option key={v} value={v}>Sort: {l}</option>)}</Select>
          <Button variant="outline" onClick={() => update({ desc: String(!desc) })}>{desc ? <><span aria-hidden>↓</span> Desc</> : <><span aria-hidden>↑</span> Asc</>}<span className="sr-only">{desc ? ", sorted descending; activate to sort ascending" : ", sorted ascending; activate to sort descending"}</span></Button>
          <Button variant="soft" onClick={random}><Dices />Random</Button>
        </div>
      </div>

      {filtersActive && (
        <div className="flex items-center gap-2 text-sm text-muted-foreground">
          <span className="tnum">{res.data ? `${res.data.total.toLocaleString()} matches` : "…"}</span>
          <button onClick={() => { setText(""); update({ q: null, difficulty: null, topic: null, company: null, progress: null, bookmarked: null, period: showPeriod ? null : undefined }); }} className="inline-flex items-center gap-1 underline"><X className="size-3" />Clear filters</button>
        </div>)}

      {selected.size > 0 && authed && (
        <div role="region" aria-label="Bulk actions" className="flex flex-wrap items-center gap-2 rounded-lg border border-accent bg-accent-soft px-3 py-2 text-sm">
          <span className="tnum font-medium">{selected.size} selected</span>
          <Dropdown.Root>
            <Dropdown.Trigger asChild><Button size="sm" variant="outline" disabled={bulkStatus.isPending}>Mark as…</Button></Dropdown.Trigger>
            <Dropdown.Portal><Dropdown.Content className="z-50 min-w-40 rounded-lg border bg-card p-1 shadow-lg">
              {STATUSES.map((s) => <Dropdown.Item key={s.id} onSelect={() => bulkStatus.mutate({ slugs: [...selected], status: s.id as Status }, { onSuccess: () => setSelected(new Set()) })}
                className="cursor-pointer rounded px-2 py-1.5 text-sm outline-none data-[highlighted]:bg-muted">{s.label}</Dropdown.Item>)}
            </Dropdown.Content></Dropdown.Portal>
          </Dropdown.Root>
          <Button size="sm" variant="outline" disabled={bulkBookmark.isPending} onClick={() => bulkBookmark.mutate([...selected], { onSuccess: () => setSelected(new Set()) })}><Bookmark />Bookmark</Button>
          <Button size="sm" variant="ghost" onClick={() => setSelected(new Set())}>Clear</Button>
          <Button size="sm" variant="ghost" className="ml-auto" onClick={() => setSelected(allOnPage ? new Set() : new Set(rows.map((r) => r.slug)))}>{allOnPage ? "Unselect page" : "Select page"}</Button>
        </div>)}

      {res.isError ? <ErrorState error={res.error} retry={() => res.refetch()} />
        : !res.isLoading && rows.length === 0 ? (
          <EmptyState title={filtersActive ? "No problems match these filters" : "No problems here"}>{filtersActive ? "Try removing a filter or searching for a different title." : emptyHint}</EmptyState>)
        : <>
            <ProblemTable rows={rows} loading={res.isLoading} showUser={authed} selected={selected} onSelect={toggleSel} />
            {res.data && <Pagination page={res.data.page} size={res.data.size} total={res.data.total} onPage={(p) => { update({ page: p === 0 ? null : String(p) }, true); }} />}
          </>}
      <p className="text-xs text-muted-foreground">Frequency score is a relative value from the source lists, not how often a question is asked. Acceptance rate is not shown because the source values are not valid percentages.</p>
    </section>
  );
}
