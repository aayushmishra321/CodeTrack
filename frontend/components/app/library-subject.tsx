"use client";
import { CheckCircle2, Clock, Search } from "lucide-react";
import Link from "next/link";
import { useMemo, useState } from "react";
import { Card } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Meter } from "@/components/ui/misc";
import { EmptyState } from "@/components/ui/states";
import { useReadChapters } from "@/lib/library-progress";
import { cn } from "@/lib/utils";

export type NoteItem = { slug: string; href: string; key: string; title: string; summary: string; minutes: number; number?: number; group?: string; find: string };
export type SectionView = { slug: string; title: string; blurb: string; notes: NoteItem[] };

/** One subject: section tabs, search, notes grouped by topic, and per-browser read progress. */
export function LibrarySubject({ sections }: { sections: SectionView[] }) {
  const { read } = useReadChapters();
  const [q, setQ] = useState("");
  const [active, setActive] = useState("all");
  const all = useMemo(() => sections.flatMap((s) => s.notes), [sections]);
  const done = all.filter((n) => read.has(n.key)).length;
  const needle = q.trim().toLowerCase();
  const visible = useMemo(() => sections
    .filter((s) => active === "all" || s.slug === active)
    .map((s) => ({ ...s, notes: s.notes.filter((n) => !needle || n.find.includes(needle)) }))
    .filter((s) => s.notes.length > 0), [sections, active, needle]);

  return (
    <>
      <Card className="mb-5 flex flex-wrap items-center gap-4 p-4">
        <div className="min-w-48 flex-1">
          <p className="text-sm font-medium">{done} of {all.length} notes read</p>
          <Meter value={done} max={all.length} label="Notes read" className="mt-2" />
        </div>
        <p className="text-xs text-muted-foreground">Progress is saved in this browser.</p>
      </Card>

      <div className="mb-6 flex flex-wrap items-center gap-2">
        <div className="relative w-full max-w-xs">
          <Search className="pointer-events-none absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" aria-hidden />
          <Input aria-label="Search this subject" placeholder="Search this subject…" className="pl-9" value={q} onChange={(e) => setQ(e.target.value)} />
        </div>
        {sections.length > 1 && [{ slug: "all", title: "All" }, ...sections].map((s) => (
          <button key={s.slug} onClick={() => setActive(s.slug)} aria-pressed={active === s.slug}
            className={cn("rounded-full border px-3 py-1.5 text-sm transition-colors", active === s.slug ? "btn-3d border-transparent font-medium" : "bg-card hover:bg-muted")}>{s.title}</button>
        ))}
      </div>

      {visible.length === 0 ? <EmptyState title="No notes match">Try a different word.</EmptyState> : visible.map((s) => {
        const groups: { name: string | null; notes: NoteItem[] }[] = [];
        for (const n of s.notes) { const g = n.group ?? null; const last = groups[groups.length - 1]; if (last && last.name === g) last.notes.push(n); else { const hit = groups.find((x) => x.name === g); if (hit) hit.notes.push(n); else groups.push({ name: g, notes: [n] }); } }
        return (
          <section key={s.slug} aria-labelledby={`sec-${s.slug}`} className="mb-10">
            <h2 id={`sec-${s.slug}`} className="text-xl font-semibold tracking-tight">{s.title}</h2>
            <p className="mb-4 text-sm text-muted-foreground">{s.blurb}</p>
            {groups.map((g) => (
              <div key={g.name ?? "_"} className="mb-6">
                {g.name && <h3 className="mb-3 text-sm font-semibold uppercase tracking-wide text-muted-foreground">{g.name}</h3>}
                <ul className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
                  {g.notes.map((n) => (
                    <li key={n.href}>
                      <Link href={n.href} className="block h-full rounded-2xl">
                        <Card className="flex h-full flex-col gap-2 p-5">
                          <div className="flex items-center justify-between text-xs text-muted-foreground">
                            {n.number ? <span className="rounded-full bg-accent-soft px-2.5 py-0.5 font-medium text-accent">Chapter {n.number}</span> : <span className="inline-flex items-center gap-1"><Clock className="size-3" aria-hidden />{n.minutes} min</span>}
                            {read.has(n.key) && <span className="inline-flex items-center gap-1 text-easy"><CheckCircle2 className="size-3.5" aria-hidden />Read</span>}
                          </div>
                          <h3 className="text-base font-semibold leading-snug">{n.title}</h3>
                          <p className="line-clamp-3 flex-1 text-sm text-muted-foreground">{n.summary}</p>
                          {n.number ? <p className="mt-1 inline-flex items-center gap-1 text-xs text-muted-foreground"><Clock className="size-3" aria-hidden />{n.minutes} min</p> : null}
                        </Card>
                      </Link>
                    </li>
                  ))}
                </ul>
              </div>
            ))}
          </section>
        );
      })}
    </>
  );
}
