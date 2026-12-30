"use client";
import { Plus } from "lucide-react";
import Link from "next/link";
import { Suspense, useState } from "react";
import { KIND_LABEL, NoteEditor } from "@/components/app/note-editor";
import { Button } from "@/components/ui/button";
import { Card, CardBody } from "@/components/ui/card";
import { Field, Input, Select } from "@/components/ui/input";
import { Pagination, PageHeader } from "@/components/ui/misc";
import { Skeleton } from "@/components/ui/skeleton";
import { EmptyState, ErrorState } from "@/components/ui/states";
import { RequireAuth } from "@/lib/auth";
import { useCollectionActions, useCollections, useDeleteNote, useNotes } from "@/lib/study";
import type { NoteKind } from "@/lib/types";
import { usePageTitle } from "@/lib/use-title";
import { useUrlParams } from "@/lib/use-url-params";
import { cn } from "@/lib/utils";

function NotesTab() {
  const [q, setQ] = useState("");
  const [kind, setKind] = useState("");
  const [page, setPage] = useState(0);
  const [editing, setEditing] = useState<number | "new" | null>(null);
  const notes = useNotes({ q: q || undefined, kind: kind || undefined, page, size: 20 });
  const del = useDeleteNote();
  const items = notes.data?.items ?? [];
  return (
    <>
      <div className="mb-4 flex flex-wrap items-center gap-2">
        <Input aria-label="Search notes" placeholder="Search notes…" className="max-w-xs" value={q} onChange={(e) => { setQ(e.target.value); setPage(0); }} />
        <Select aria-label="Note type" value={kind} onChange={(e) => { setKind(e.target.value); setPage(0); }}><option value="">All types</option>{(Object.keys(KIND_LABEL) as NoteKind[]).map((k) => <option key={k} value={k}>{k === "MISTAKE" ? "Mistake journal" : KIND_LABEL[k]}</option>)}</Select>
        {editing === null && <Button variant="primary" className="ml-auto" onClick={() => setEditing("new")}><Plus />New note</Button>}
      </div>
      {editing === "new" && <div className="mb-4"><NoteEditor onDone={() => setEditing(null)} /></div>}
      {notes.isLoading ? <Skeleton className="h-32" /> : notes.error ? <ErrorState error={notes.error} retry={() => notes.refetch()} /> : items.length === 0 ? (
        <EmptyState title={q || kind ? "No notes match" : "No notes yet"}>{q || kind ? "Try a different search or type." : "Write down patterns, code snippets and the mistakes you keep making. Notes are private to you."}</EmptyState>) : (
        <div className="space-y-3">{items.map((n) => editing === n.id ? <NoteEditor key={n.id} note={n} onDone={() => setEditing(null)} /> : (
          <Card key={n.id}><CardBody className="pt-5"><div className="flex flex-wrap items-start justify-between gap-2">
            <div><h2 className="font-semibold">{n.title}</h2><p className="mt-0.5 text-xs text-muted-foreground">{KIND_LABEL[n.kind]}{n.problemSlug && <> · <Link href={`/problems/${n.problemSlug}`} className="text-accent underline">{n.problemTitle}</Link></>} · updated {new Date(n.updatedAt).toLocaleDateString(undefined, { dateStyle: "medium" })}</p></div>
            <div className="flex gap-1"><Button size="sm" variant="ghost" onClick={() => setEditing(n.id)} aria-label={`Edit ${n.title}`}>Edit</Button><Button size="sm" variant="ghost" aria-label={`Delete ${n.title}`} onClick={() => { if (window.confirm("Delete this note?")) del.mutate(n.id); }}>Delete</Button></div></div>
            {n.bodyMd && <p className="mt-3 whitespace-pre-wrap break-words text-sm text-muted-foreground">{n.bodyMd}</p>}</CardBody></Card>))}</div>)}
      {notes.data && notes.data.total > notes.data.size && <div className="pt-4"><Pagination page={page} size={notes.data.size} total={notes.data.total} onPage={setPage} /></div>}
    </>
  );
}

function CollectionsTab() {
  const q = useCollections();
  const { create } = useCollectionActions();
  const [name, setName] = useState(""); const [desc, setDesc] = useState("");
  return (
    <>
      <form className="mb-6 grid gap-3 sm:grid-cols-3" onSubmit={(e) => { e.preventDefault(); create.mutate({ name, description: desc || undefined }, { onSuccess: () => { setName(""); setDesc(""); } }); }}>
        <Field label="New collection" htmlFor="cn"><Input id="cn" value={name} onChange={(e) => setName(e.target.value)} maxLength={120} required placeholder="e.g. Graph problems to redo" /></Field>
        <Field label="Description" htmlFor="cd" hint="Optional"><Input id="cd" value={desc} onChange={(e) => setDesc(e.target.value)} maxLength={500} /></Field>
        <div className="flex items-end"><Button type="submit" variant="primary" disabled={create.isPending}>Create collection</Button></div>
      </form>
      {q.isLoading ? <Skeleton className="h-24" /> : q.error ? <ErrorState error={q.error} retry={() => q.refetch()} /> : (q.data ?? []).length === 0 ? <EmptyState title="No collections yet">Group problems into your own lists, such as &ldquo;Revise before the onsite&rdquo;. Add problems from any problem page.</EmptyState> : (
        <div className="grid gap-4 md:grid-cols-2">{q.data!.map((c) => <Card key={c.id}><CardBody className="pt-5"><Link href={`/collections/${c.id}`} className="text-lg font-semibold hover:text-accent hover:underline">{c.name}</Link>
          {c.description && <p className="mt-1 text-sm text-muted-foreground">{c.description}</p>}<p className="tnum mt-2 text-sm">{c.problemCount} problem{c.problemCount === 1 ? "" : "s"}</p></CardBody></Card>)}</div>)}
    </>
  );
}

function View() {
  const { sp, update } = useUrlParams();
  const tab = sp.get("tab") === "collections" ? "collections" : "notes";
  return (
    <>
      <PageHeader title="Notes" description="Private notes, snippets, patterns, your mistake journal and problem collections." />
      <div className="mb-5 flex gap-1 border-b" role="tablist" aria-label="Notes sections">
        {([["notes", "Notes and mistakes"], ["collections", "Collections"]] as const).map(([id, label]) => (
          <button key={id} role="tab" aria-selected={tab === id} onClick={() => update({ tab: id === "notes" ? null : id })} className={cn("-mb-px border-b-2 px-4 py-2 text-sm font-medium", tab === id ? "border-accent text-accent" : "border-transparent text-muted-foreground hover:text-foreground")}>{label}</button>))}
      </div>
      {tab === "notes" ? <NotesTab /> : <CollectionsTab />}
    </>
  );
}

export default function NotesPage() { usePageTitle("Notes"); return <RequireAuth><Suspense><View /></Suspense></RequireAuth>; }
