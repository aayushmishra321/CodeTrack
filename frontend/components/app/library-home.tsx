"use client";
import { BookOpenCheck, Search } from "lucide-react";
import Link from "next/link";
import { useEffect, useMemo, useState } from "react";
import { SubjectIcon } from "@/components/app/library-icons";
import { Card } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Meter } from "@/components/ui/misc";
import { useReadChapters } from "@/lib/library-progress";

export type SubjectCard = { slug: string; title: string; icon: string; blurb: string; total: number; sections: string[]; keys: string[] };
type Hit = { t: string; s: string; c: string; g: string; u: string; d: string };

/** Subject grid, per-subject progress (kept in this browser) and a search across every note title. */
export function LibraryHome({ subjects }: { subjects: SubjectCard[] }) {
  const { read } = useReadChapters();
  const [q, setQ] = useState("");
  const [index, setIndex] = useState<Hit[] | null>(null);
  const [failed, setFailed] = useState(false);
  const titles = useMemo(() => Object.fromEntries(subjects.map((s) => [s.slug, s.title])), [subjects]);
  const all = subjects.reduce((n, s) => n + s.total, 0);
  const done = subjects.reduce((n, s) => n + s.keys.filter((k) => read.has(k)).length, 0);
  const needle = q.trim().toLowerCase();

  useEffect(() => {   // the index is ~100 KB, so it is fetched on first keystroke instead of with the page
    if (!needle || index || failed) return;
    fetch("/library-index.json").then((r) => (r.ok ? r.json() : Promise.reject())).then(setIndex).catch(() => setFailed(true));
  }, [needle, index, failed]);

  const hits = useMemo(() => {
    if (!needle || !index) return [];
    const words = needle.split(/\s+/);
    return index
      .map((h) => { const title = h.t.toLowerCase(), rest = `${h.g} ${h.d} ${titles[h.s] ?? ""}`.toLowerCase();
        const ok = words.every((w) => title.includes(w) || rest.includes(w)); return ok ? { h, score: words.reduce((n, w) => n + (title.includes(w) ? 2 : 0), 0) } : null; })
      .filter((x): x is { h: Hit; score: number } => x !== null).sort((a, b) => b.score - a.score).slice(0, 40).map((x) => x.h);
  }, [needle, index, titles]);

  return (
    <>
      <Card className="mb-5 flex flex-wrap items-center gap-4 p-4">
        <span className="grid size-11 place-items-center rounded-xl bg-gradient-to-br from-blue-600 to-teal-500 text-white shadow-lg shadow-blue-600/30"><BookOpenCheck className="size-5" aria-hidden /></span>
        <div className="min-w-48 flex-1">
          <p className="text-sm font-medium">{done} of {all} notes read</p>
          <Meter value={done} max={all} label="Notes read" className="mt-2" />
        </div>
        <p className="text-xs text-muted-foreground">Progress is saved in this browser.</p>
      </Card>

      <div className="relative mb-6 max-w-md">
        <Search className="pointer-events-none absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" aria-hidden />
        <Input aria-label="Search all notes" placeholder="Search every note: paging, CAP, normalization…" className="pl-9" value={q} onChange={(e) => setQ(e.target.value)} />
      </div>

      {needle ? (
        <section aria-label="Search results">
          {failed ? <p className="text-sm text-muted-foreground">Search is unavailable right now. Browse the subjects instead.</p>
            : !index ? <p className="text-sm text-muted-foreground" role="status">Loading…</p>
            : hits.length === 0 ? <p className="text-sm text-muted-foreground" role="status">No notes match “{q.trim()}”. Try a shorter word such as “cache”, “deadlock” or “join”.</p>
            : (
              <>
                <p className="mb-3 text-sm text-muted-foreground" role="status">{hits.length === 40 ? "Top 40 matches" : `${hits.length} ${hits.length === 1 ? "match" : "matches"}`}</p>
                <ul className="grid gap-3 sm:grid-cols-2">
                  {hits.map((h) => (
                    <li key={h.u}>
                      <Link href={h.u} className="block h-full rounded-2xl">
                        <Card className="h-full p-4">
                          <p className="mb-1 text-xs text-muted-foreground">{titles[h.s]}{h.g ? ` · ${h.g}` : ""}</p>
                          <h2 className="text-sm font-semibold leading-snug">{h.t}</h2>
                          {h.d && <p className="mt-1 line-clamp-2 text-xs text-muted-foreground">{h.d}</p>}
                        </Card>
                      </Link>
                    </li>
                  ))}
                </ul>
              </>
            )}
        </section>
      ) : (
        <ul className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
          {subjects.map((s) => {
            const n = s.keys.filter((k) => read.has(k)).length;
            return (
              <li key={s.slug}>
                <Link href={`/library/${s.slug}`} className="block h-full rounded-2xl">
                  <Card className="flex h-full flex-col gap-3 p-5">
                    <div className="flex items-center gap-3">
                      <span className="grid size-10 shrink-0 place-items-center rounded-xl bg-accent-soft text-accent"><SubjectIcon name={s.icon} className="size-5" /></span>
                      <div className="min-w-0">
                        <h2 className="text-base font-semibold leading-snug">{s.title}</h2>
                        <p className="text-xs text-muted-foreground">{s.total} notes · {s.sections.join(" · ")}</p>
                      </div>
                    </div>
                    <p className="line-clamp-3 flex-1 text-sm text-muted-foreground">{s.blurb}</p>
                    <div>
                      <Meter value={n} max={s.total} label={`${s.title} notes read`} />
                      <p className="mt-1.5 text-xs text-muted-foreground">{n} of {s.total} read</p>
                    </div>
                  </Card>
                </Link>
              </li>
            );
          })}
        </ul>
      )}
    </>
  );
}
