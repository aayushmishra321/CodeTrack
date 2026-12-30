"use client";
import Link from "next/link";
import { useState } from "react";
import { NoteEditor, KIND_LABEL } from "@/components/app/note-editor";
import { Button } from "@/components/ui/button";
import { Card, CardBody, CardHeader } from "@/components/ui/card";
import { Select } from "@/components/ui/input";
import { useCollectionActions, useCollections, useCollectionsContaining, useDeleteNote, useNotes, useSetRevision } from "@/lib/study";
import type { Progress } from "@/lib/types";

export function ProblemExtras({ slug, title, progress }: { slug: string; title: string; progress?: Progress }) {
  const notes = useNotes({ problem: slug, size: 50 });
  const del = useDeleteNote();
  const cols = useCollections();
  const containing = useCollectionsContaining(slug, true);
  const act = useCollectionActions();
  const setRev = useSetRevision();
  const [editing, setEditing] = useState<number | "new" | null>(null);
  const [pick, setPick] = useState("");
  const inCols = new Set(containing.data ?? []);
  const available = (cols.data ?? []).filter((c) => !inCols.has(c.id));
  const scheduled = !!progress?.revisionDueAt;   // revision_due_at is kept in sync with the schedule
  const solved = !!progress?.solvedAt && progress.status !== "MASTERED";
  return (
    <>
      <Card><CardHeader title="Revision" description="Solved problems return on a spaced schedule" /><CardBody className="text-sm">
        {scheduled ? <div className="flex flex-wrap items-center gap-3"><span>In your revision schedule.</span><Button asChild size="sm" variant="outline"><Link href="/revision">Open Revision Center</Link></Button><Button size="sm" variant="ghost" disabled={setRev.isPending} onClick={() => setRev.mutate({ slug, on: false })}>Remove</Button></div>
          : solved ? <Button size="sm" variant="outline" disabled={setRev.isPending} onClick={() => setRev.mutate({ slug, on: true })}>Add to revision</Button>
          : <p className="text-muted-foreground">Mark this problem solved and it is scheduled for review automatically.</p>}
      </CardBody></Card>

      <Card><CardHeader title="Collections" /><CardBody className="space-y-3 text-sm">
        {(cols.data ?? []).filter((c) => inCols.has(c.id)).map((c) => <div key={c.id} className="flex items-center justify-between gap-2"><Link href={`/collections/${c.id}`} className="font-medium hover:text-accent hover:underline">{c.name}</Link>
          <Button size="sm" variant="ghost" aria-label={`Remove from ${c.name}`} onClick={() => act.remove.mutate({ id: c.id, slug })}>Remove</Button></div>)}
        {cols.data && cols.data.length === 0 ? <p className="text-muted-foreground">You have no collections yet. <Link href="/notes?tab=collections" className="text-accent underline">Create one</Link>.</p> : available.length > 0 && (
          <div className="flex gap-2"><Select aria-label="Collection to add to" value={pick} onChange={(e) => setPick(e.target.value)}><option value="">Add to a collection…</option>{available.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}</Select>
            <Button size="sm" disabled={!pick || act.add.isPending} onClick={() => { act.add.mutate({ id: Number(pick), slug }); setPick(""); }}>Add</Button></div>)}
      </CardBody></Card>

      <Card><CardHeader title="Your notes" description={`Private notes about ${title}`} action={editing === null && <Button size="sm" variant="outline" onClick={() => setEditing("new")}>New note</Button>} /><CardBody className="space-y-3">
        {editing === "new" && <NoteEditor problemSlug={slug} onDone={() => setEditing(null)} />}
        {(notes.data?.items ?? []).map((n) => editing === n.id ? <NoteEditor key={n.id} note={n} problemSlug={slug} onDone={() => setEditing(null)} /> : (
          <div key={n.id} className="rounded-lg border p-3 text-sm"><div className="flex items-center justify-between gap-2"><span className="font-medium">{n.title} <span className="ml-1 text-xs font-normal text-muted-foreground">{KIND_LABEL[n.kind]}</span></span>
            <span className="flex gap-1"><Button size="sm" variant="ghost" onClick={() => setEditing(n.id)} aria-label={`Edit ${n.title}`}>Edit</Button>
              <Button size="sm" variant="ghost" aria-label={`Delete ${n.title}`} onClick={() => { if (window.confirm("Delete this note?")) del.mutate(n.id); }}>Delete</Button></span></div>
            {n.bodyMd && <p className="mt-2 whitespace-pre-wrap break-words text-muted-foreground">{n.bodyMd}</p>}</div>))}
        {notes.data && notes.data.items.length === 0 && editing === null && <p className="text-sm text-muted-foreground">No notes on this problem yet. Mistakes and patterns you write down here also show in the Notes section.</p>}
      </CardBody></Card>
    </>
  );
}
