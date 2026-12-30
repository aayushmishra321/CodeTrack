"use client";
import { BookOpenCheck, CheckCircle2, Clock, Search } from "lucide-react";
import Link from "next/link";
import { useMemo, useState } from "react";
import { Card } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Meter } from "@/components/ui/misc";
import { EmptyState } from "@/components/ui/states";
import { useReadChapters } from "@/lib/library-progress";
import type { Chapter } from "@/lib/library";
import { cn } from "@/lib/utils";

type Item = Pick<Chapter, "slug" | "number" | "title" | "group" | "summary" | "minutes"> & { find: string };

/** Search + group filter + per-browser "read" progress. Chapters are plain data from the server; nothing here talks to the backend. */
export function LibraryIndex({ chapters, groups }: { chapters: Item[]; groups: string[] }) {
  const [q, setQ] = useState("");
  const [group, setGroup] = useState("All");
  const { read } = useReadChapters();
  const shown = useMemo(() => {
    const needle = q.trim().toLowerCase();
    return chapters.filter((c) => (group === "All" || c.group === group) && (!needle || c.find.includes(needle)));
  }, [chapters, q, group]);
  const done = chapters.filter((c) => read.has(c.slug)).length;
  return (
    <>
      <Card className="mb-5 flex flex-wrap items-center gap-4 p-4">
        <span className="grid size-11 place-items-center rounded-xl bg-gradient-to-br from-blue-600 to-teal-500 text-white shadow-lg shadow-blue-600/30"><BookOpenCheck className="size-5" aria-hidden /></span>
        <div className="min-w-48 flex-1">
          <p className="text-sm font-medium">{done} of {chapters.length} chapters read</p>
          <Meter value={done} max={chapters.length} label="Chapters read" className="mt-2" />
        </div>
        <p className="text-xs text-muted-foreground">Progress is saved in this browser.</p>
      </Card>
      <div className="mb-4 flex flex-wrap items-center gap-2">
        <div className="relative w-full max-w-xs">
          <Search className="pointer-events-none absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" aria-hidden />
          <Input aria-label="Search chapters" placeholder="Search chapters and topics…" className="pl-9" value={q} onChange={(e) => setQ(e.target.value)} />
        </div>
        {["All", ...groups].map((g) => (
          <button key={g} onClick={() => setGroup(g)} aria-pressed={group === g}
            className={cn("rounded-full border px-3 py-1.5 text-sm transition-colors", group === g ? "btn-3d border-transparent font-medium" : "bg-card hover:bg-muted")}>{g}</button>
        ))}
      </div>
      {shown.length === 0 ? <EmptyState title="No chapters match">Try a different word, such as “cache”, “sharding” or “queue”.</EmptyState> : (
        <ul className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
          {shown.map((c) => (
            <li key={c.slug}>
              <Link href={`/library/${c.slug}`} className="block h-full rounded-2xl">
                <Card className="flex h-full flex-col gap-2 p-5">
                  <div className="flex items-center justify-between text-xs text-muted-foreground">
                    <span className="rounded-full bg-accent-soft px-2.5 py-0.5 font-medium text-accent">Chapter {c.number}</span>
                    {read.has(c.slug) && <span className="inline-flex items-center gap-1 text-easy"><CheckCircle2 className="size-3.5" aria-hidden />Read</span>}
                  </div>
                  <h2 className="text-base font-semibold leading-snug">{c.title}</h2>
                  <p className="line-clamp-3 flex-1 text-sm text-muted-foreground">{c.summary}</p>
                  <p className="mt-1 flex items-center gap-3 text-xs text-muted-foreground"><span>{c.group}</span><span className="inline-flex items-center gap-1"><Clock className="size-3" aria-hidden />{c.minutes} min</span></p>
                </Card>
              </Link>
            </li>
          ))}
        </ul>
      )}
    </>
  );
}
