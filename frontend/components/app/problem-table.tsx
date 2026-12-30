"use client";
import { ExternalLink } from "lucide-react";
import Link from "next/link";
import { Checkbox } from "@/components/ui/misc";
import { DifficultyBadge } from "@/components/ui/badge";
import { Skeleton } from "@/components/ui/skeleton";
import type { ProblemRow } from "@/lib/types";
import { BookmarkButton } from "./bookmark-button";
import { StatusMenu } from "./status-menu";

export function ProblemTable({ rows, loading, selected, onSelect, showUser }: {
  rows: ProblemRow[]; loading?: boolean; selected?: Set<string>; onSelect?: (slug: string, on: boolean) => void; showUser: boolean;
}) {
  const selectable = !!onSelect && showUser;
  return (
    <div className="overflow-x-auto glass-panel rounded-2xl border border-white/50 bg-card dark:border-white/10">
      <table className="w-full text-sm">
        <caption className="sr-only">Problems</caption>
        <thead>
          <tr className="border-b text-left text-xs uppercase tracking-wide text-muted-foreground">
            {selectable && <th className="w-10 py-2.5 pl-4"><span className="sr-only">Select</span></th>}
            <th className="w-10 py-2.5 pl-2">{showUser ? <span className="sr-only">Status</span> : null}</th>
            <th className="py-2.5 pr-3">Title</th>
            <th className="py-2.5 pr-3">Difficulty</th>
            <th className="hidden py-2.5 pr-3 md:table-cell" title="Relative score from the source list, not an interview count">Freq. score</th>
            <th className="hidden py-2.5 pr-3 lg:table-cell">Companies</th>
            <th className="py-2.5 pr-4 text-right"><span className="sr-only">Actions</span></th>
          </tr>
        </thead>
        <tbody>
          {loading && Array.from({ length: 8 }, (_, i) => (
            <tr key={i} className="border-b last:border-0"><td colSpan={7} className="px-4 py-3"><Skeleton className="h-5 w-full" /></td></tr>))}
          {!loading && rows.map((r) => (
            <tr key={r.slug} className="border-b last:border-0 hover:bg-muted/50">
              {selectable && <td className="py-2 pl-4"><Checkbox checked={selected?.has(r.slug)} onCheckedChange={(v) => onSelect?.(r.slug, v === true)} aria-label={`Select ${r.title}`} /></td>}
              <td className="py-2 pl-2"><StatusMenu slug={r.slug} title={r.title} status={r.userStatus} /></td>
              <td className="w-full max-w-0 py-2 pr-3">
                <Link href={`/problems/${r.slug}`} className="block truncate font-medium hover:text-accent hover:underline">{r.title}</Link>
                <div className="mt-0.5 hidden gap-1 truncate text-xs text-muted-foreground sm:flex">{r.topics.slice(0, 3).map((t) => t.name).join(" · ")}{r.topics.length > 3 && ` +${r.topics.length - 3}`}</div>
              </td>
              <td className="py-2 pr-3"><DifficultyBadge difficulty={r.difficulty} /></td>
              <td className="tnum hidden py-2 pr-3 md:table-cell">{r.frequencyScore == null ? "–" : (
                <span className="inline-flex items-center gap-2"><span className="inline-block h-1.5 w-12 overflow-hidden rounded-full bg-muted" aria-hidden><span className="block h-full bg-accent" style={{ width: `${r.frequencyScore}%` }} /></span>{r.frequencyScore.toFixed(1)}</span>)}</td>
              <td className="tnum hidden py-2 pr-3 text-muted-foreground lg:table-cell">{r.companyCount}</td>
              <td className="py-2 pr-4">
                <div className="flex items-center justify-end gap-0.5">
                  <BookmarkButton slug={r.slug} title={r.title} on={r.bookmarked} />
                  <a href={r.url} target="_blank" rel="noopener noreferrer" aria-label={`Open ${r.title} on LeetCode (new tab)`} className="grid size-8 place-items-center rounded text-muted-foreground hover:bg-muted"><ExternalLink className="size-4" /></a>
                </div>
              </td>
            </tr>))}
        </tbody>
      </table>
    </div>
  );
}
