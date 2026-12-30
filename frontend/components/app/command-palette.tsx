"use client";
import { Command } from "cmdk";
import { Building2, Library } from "lucide-react";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { NAV } from "@/lib/nav";
import type { CompanyCard, Page, ProblemRow } from "@/lib/types";

function useDebounced<T>(v: T, ms = 200) {
  const [d, setD] = useState(v);
  useEffect(() => { const t = setTimeout(() => setD(v), ms); return () => clearTimeout(t); }, [v, ms]);
  return d;
}

export function CommandPalette({ open, onOpenChange }: { open: boolean; onOpenChange: (o: boolean) => void }) {
  const router = useRouter();
  const [q, setQ] = useState("");
  const dq = useDebounced(q.trim());
  const search = useQuery({
    queryKey: ["palette", dq], enabled: open && dq.length >= 2,
    queryFn: async () => {
      const [p, c] = await Promise.all([api<Page<ProblemRow>>("/problems", { query: { q: dq, size: 6 } }), api<Page<CompanyCard>>("/companies", { query: { q: dq, size: 6 } })]);
      return { problems: p.items, companies: c.items };
    },
  });
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => { if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === "k") { e.preventDefault(); onOpenChange(!open); } };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [open, onOpenChange]);

  const go = (href: string) => { onOpenChange(false); setQ(""); router.push(href); };
  return (
    <Command.Dialog open={open} onOpenChange={onOpenChange} label="Command palette" shouldFilter={false}
      overlayClassName="fixed inset-0 z-50 bg-black/40" contentClassName="fixed left-1/2 top-[15%] z-50 w-[min(92vw,36rem)] -translate-x-1/2 overflow-hidden rounded-xl border bg-card shadow-2xl">
      <Command.Input value={q} onValueChange={setQ} placeholder="Search problems, companies, or jump to a page…" className="h-12 w-full border-b bg-transparent px-4 text-sm outline-none" />
      <Command.List className="max-h-[22rem] overflow-auto p-2">
        <Command.Empty className="px-3 py-8 text-center text-sm text-muted-foreground">{search.isFetching ? "Searching…" : "No results"}</Command.Empty>
        {search.data && search.data.problems.length > 0 && (
          <Command.Group heading="Problems" className="[&_[cmdk-group-heading]]:px-2 [&_[cmdk-group-heading]]:py-1 [&_[cmdk-group-heading]]:text-xs [&_[cmdk-group-heading]]:text-muted-foreground">
            {search.data.problems.map((p) => (
              <Command.Item key={p.slug} value={`p-${p.slug}`} onSelect={() => go(`/problems/${p.slug}`)} className="flex cursor-pointer items-center gap-2 rounded px-2 py-2 text-sm data-[selected=true]:bg-muted">
                <Library className="size-4 text-muted-foreground" aria-hidden /><span className="flex-1 truncate">{p.title}</span><span className="text-xs text-muted-foreground">{p.difficulty.toLowerCase()}</span>
              </Command.Item>))}
          </Command.Group>)}
        {search.data && search.data.companies.length > 0 && (
          <Command.Group heading="Companies" className="[&_[cmdk-group-heading]]:px-2 [&_[cmdk-group-heading]]:py-1 [&_[cmdk-group-heading]]:text-xs [&_[cmdk-group-heading]]:text-muted-foreground">
            {search.data.companies.map((c) => (
              <Command.Item key={c.slug} value={`c-${c.slug}`} onSelect={() => go(`/companies/${c.slug}`)} className="flex cursor-pointer items-center gap-2 rounded px-2 py-2 text-sm data-[selected=true]:bg-muted">
                <Building2 className="size-4 text-muted-foreground" aria-hidden /><span className="flex-1 truncate">{c.name}</span><span className="tnum text-xs text-muted-foreground">{c.totalProblems} problems</span>
              </Command.Item>))}
          </Command.Group>)}
        <Command.Group heading="Go to" className="[&_[cmdk-group-heading]]:px-2 [&_[cmdk-group-heading]]:py-1 [&_[cmdk-group-heading]]:text-xs [&_[cmdk-group-heading]]:text-muted-foreground">
          {NAV.filter((n) => !n.phase && (!q || n.label.toLowerCase().includes(q.toLowerCase()))).map((n) => (
            <Command.Item key={n.href} value={`n-${n.href}`} onSelect={() => go(n.href)} className="flex cursor-pointer items-center gap-2 rounded px-2 py-2 text-sm data-[selected=true]:bg-muted">
              <n.icon className="size-4 text-muted-foreground" aria-hidden />{n.label}
            </Command.Item>))}
        </Command.Group>
      </Command.List>
    </Command.Dialog>
  );
}
