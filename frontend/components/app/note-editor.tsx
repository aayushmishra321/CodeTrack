"use client";
import { useState } from "react";
import { Button } from "@/components/ui/button";
import { Field, Input, Select } from "@/components/ui/input";
import { useSaveNote } from "@/lib/study";
import type { Note, NoteKind } from "@/lib/types";

export const KIND_LABEL: Record<NoteKind, string> = { NOTE: "Note", SNIPPET: "Snippet", PATTERN: "Pattern", MISTAKE: "Mistake" };

/** Notes are stored and shown as plain text; Markdown is not rendered. */
export function NoteEditor({ note, problemSlug, onDone }: { note?: Note; problemSlug?: string; onDone: () => void }) {
  const save = useSaveNote();
  const [kind, setKind] = useState<NoteKind>(note?.kind ?? "NOTE");
  const [title, setTitle] = useState(note?.title ?? "");
  const [body, setBody] = useState(note?.bodyMd ?? "");
  const [slug, setSlug] = useState(note?.problemSlug ?? problemSlug ?? "");
  const id = note ? `n${note.id}` : `n-new-${problemSlug ?? "x"}`;
  return (
    <form className="space-y-3 glass-panel rounded-2xl border border-white/50 bg-card p-4 dark:border-white/10" onSubmit={(e) => { e.preventDefault(); save.mutate({ id: note?.id, body: { kind, title, bodyMd: body, problemSlug: slug || undefined, companySlug: note?.companySlug, topicSlug: note?.topicSlug } }, { onSuccess: onDone }); }}>
      <div className="grid gap-3 sm:grid-cols-3">
        <div className="sm:col-span-2"><Field label="Title" htmlFor={`${id}-t`}><Input id={`${id}-t`} value={title} onChange={(e) => setTitle(e.target.value)} maxLength={200} required /></Field></div>
        <Field label="Type" htmlFor={`${id}-k`}><Select id={`${id}-k`} className="w-full" value={kind} onChange={(e) => setKind(e.target.value as NoteKind)}>{(Object.keys(KIND_LABEL) as NoteKind[]).map((k) => <option key={k} value={k}>{KIND_LABEL[k]}</option>)}</Select></Field>
      </div>
      {!problemSlug && <Field label="Problem" htmlFor={`${id}-p`} hint="Optional: the problem's slug, e.g. two-sum"><Input id={`${id}-p`} value={slug} onChange={(e) => setSlug(e.target.value.trim())} /></Field>}
      <Field label="Text" htmlFor={`${id}-b`} hint="Plain text, up to 20,000 characters"><textarea id={`${id}-b`} value={body} onChange={(e) => setBody(e.target.value)} rows={6} maxLength={20000} className="w-full rounded-md border border-input bg-card px-3 py-2 font-mono text-sm" /></Field>
      <div className="flex gap-2"><Button type="submit" variant="primary" size="sm" disabled={save.isPending}>Save note</Button><Button type="button" size="sm" variant="ghost" onClick={onDone}>Cancel</Button></div>
    </form>
  );
}
