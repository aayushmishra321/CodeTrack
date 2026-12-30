"use client";
import { Loader2, MessageSquarePlus, Send, Sparkles, Trash2 } from "lucide-react";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { Suspense, useEffect, useRef, useState } from "react";
import { MiniMarkdown } from "@/components/app/mini-markdown";
import { Button } from "@/components/ui/button";
import { Card, CardBody } from "@/components/ui/card";
import { Field, Select } from "@/components/ui/input";
import { PageHeader } from "@/components/ui/misc";
import { Skeleton } from "@/components/ui/skeleton";
import { ErrorState } from "@/components/ui/states";
import { RequireAuth } from "@/lib/auth";
import { KINDS, useAsk, useConversation, useConversations, useDeleteConversation, useMentorStatus, type MentorKind } from "@/lib/phase6";
import { LANGS, type Lang } from "@/lib/practice";
import { api } from "@/lib/api";
import { usePageTitle } from "@/lib/use-title";
import { cn } from "@/lib/utils";

function Chat() {
  const sp = useSearchParams();
  const status = useMentorStatus();
  const list = useConversations();
  const del = useDeleteConversation();
  const ask = useAsk();
  const [id, setId] = useState<number | null>(null);
  const detail = useConversation(id);
  const [kind, setKind] = useState<MentorKind>(sp.get("problem") ? "HINT" : "CHAT");
  const [slug, setSlug] = useState(sp.get("problem") ?? "");
  const [lang, setLang] = useState<Lang>("python");
  const [message, setMessage] = useState("");
  const [code, setCode] = useState("");
  const [useDraft, setUseDraft] = useState(true);
  const end = useRef<HTMLDivElement>(null);
  const def = KINDS.find((k) => k.id === kind)!;
  const s = status.data;
  const locked = id !== null; // a conversation keeps its kind and problem

  useEffect(() => { end.current?.scrollIntoView({ block: "end" }); }, [detail.data?.messages.length, ask.isPending]);

  async function send() {
    const text = message.trim();
    if (!text && kind !== "RECOMMEND") return;
    let body = code.trim();
    if (def.code && !body && useDraft && slug) {
      try { const d = await api<{ language: Lang; code: string }[]>(`/drafts/${slug}`); body = d.find((x) => x.language === lang)?.code ?? ""; } catch { /* no draft: validation below explains */ }
    }
    ask.mutate({ kind, message: text || "What should I work on next?", problemSlug: def.problem || slug ? slug || undefined : undefined, conversationId: id ?? undefined, code: def.code ? body || undefined : undefined, language: def.code ? lang : undefined },
      { onSuccess: (r) => { setId(r.conversationId); setMessage(""); } });
  }

  if (status.isLoading) return <Skeleton className="h-64" />;
  if (status.error || !s) return <ErrorState error={status.error} retry={() => status.refetch()} />;

  return (
    <div className="grid gap-4 lg:grid-cols-[16rem_minmax(0,1fr)]">
      <aside aria-label="Conversations" className="space-y-2">
        <Button variant="primary" className="w-full" onClick={() => { setId(null); setMessage(""); setCode(""); }}><MessageSquarePlus />New conversation</Button>
        {list.isLoading ? <Skeleton className="h-24" /> : (list.data ?? []).length === 0 ? <p className="px-1 text-sm text-muted-foreground">No conversations yet.</p> : (
          <ul className="space-y-1">{(list.data ?? []).map((c) => (
            <li key={c.id} className="group flex items-center gap-1">
              <button onClick={() => { setId(c.id); setKind(c.kind); setSlug(c.problemSlug ?? ""); }} aria-current={c.id === id ? "true" : undefined} className={cn("min-w-0 flex-1 rounded-md px-2.5 py-2 text-left text-sm hover:bg-muted", c.id === id && "bg-accent-soft")}>
                <span className="block truncate font-medium">{c.problemTitle ?? KINDS.find((k) => k.id === c.kind)?.label}</span>
                <span className="block truncate text-xs text-muted-foreground">{c.preview}</span></button>
              <button aria-label={`Delete conversation: ${c.preview}`} onClick={() => del.mutate(c.id, { onSuccess: () => { if (c.id === id) setId(null); } })} className="rounded p-1.5 text-muted-foreground hover:bg-muted hover:text-danger"><Trash2 className="size-4" /></button></li>))}</ul>)}
      </aside>

      <section aria-label="Mentor" className="min-w-0 space-y-3">
        {!s.enabled && (
          <div role="status" className="rounded-xl border border-medium bg-medium-soft p-4 text-sm">
            <p className="font-medium">The AI mentor is not configured on this server.</p>
            <p className="mt-1 text-muted-foreground">An administrator needs to set <code className="rounded bg-muted px-1">GEMINI_API_KEY</code> in the backend environment and restart. Everything else in CodeTrack works without it.</p>
          </div>)}
        <p className="rounded-lg border bg-muted/40 px-3 py-2 text-xs text-muted-foreground">AI-generated. It can be wrong, and it is never a judge result: your solved status and XP only come from judged submissions. Your message, the code you attach and basic problem details are sent to Google Gemini; your name and email are not.</p>

        <Card><CardBody className="space-y-2 pt-4 min-h-40">
          {id === null ? <p className="text-sm text-muted-foreground">{def.help} Pick a kind below and write your question.</p> : detail.isLoading ? <Skeleton className="h-24" /> : detail.error ? <ErrorState error={detail.error} retry={() => detail.refetch()} /> : (
            <ol className="space-y-3" aria-live="polite">{detail.data?.messages.map((m, i) => (
              <li key={i} className={cn("rounded-lg px-3 py-2 text-sm", m.role === "user" ? "ml-8 bg-accent-soft" : "mr-8 border bg-card")}>
                <div className="mb-1 flex items-center gap-1.5 text-xs font-medium text-muted-foreground">{m.role === "user" ? "You" : <><Sparkles className="size-3" aria-hidden />Mentor <span className="rounded bg-muted px-1">AI · unverified</span></>}{m.codeAttached && <span>· code attached</span>}</div>
                {m.role === "user" ? <p className="whitespace-pre-wrap break-words">{m.text}</p> : <MiniMarkdown text={m.text} />}</li>))}
              {ask.isPending && <li className="mr-8 flex items-center gap-2 text-sm text-muted-foreground" role="status"><Loader2 className="size-4 animate-spin" />Thinking…</li>}
            </ol>)}
          <div ref={end} />
        </CardBody></Card>

        <Card><CardBody className="space-y-3 pt-4">
          <div className="grid gap-3 sm:grid-cols-3">
            <Field label="What do you need?" htmlFor="kind"><Select id="kind" className="w-full" value={kind} disabled={locked} onChange={(e) => setKind(e.target.value as MentorKind)}>{KINDS.map((k) => <option key={k.id} value={k.id}>{k.label}</option>)}</Select></Field>
            {(def.problem || slug) && <Field label="Problem" htmlFor="slug" hint={def.problem ? "Required" : "Optional"}><input id="slug" value={slug} disabled={locked} onChange={(e) => setSlug(e.target.value.trim().toLowerCase())} placeholder="e.g. two-sum" className="h-9 w-full rounded-md border bg-card px-3 text-sm" /></Field>}
            {def.code && <Field label="Language" htmlFor="mlang"><Select id="mlang" className="w-full" value={lang} onChange={(e) => setLang(e.target.value as Lang)}>{LANGS.map((l) => <option key={l.id} value={l.id}>{l.label}</option>)}</Select></Field>}
          </div>
          {def.code && (<div><label htmlFor="mcode" className="mb-1 block text-sm font-medium">Your code</label>
            <textarea id="mcode" value={code} onChange={(e) => setCode(e.target.value)} rows={6} maxLength={s.maxCodeChars} spellCheck={false} placeholder="Paste code, or leave empty to use your saved draft for this problem and language." className="w-full rounded-md border bg-card p-2 font-mono text-xs" />
            <label className="mt-1 flex items-center gap-2 text-xs text-muted-foreground"><input type="checkbox" checked={useDraft} onChange={(e) => setUseDraft(e.target.checked)} />Use my saved workspace draft when this box is empty</label></div>)}
          <div><label htmlFor="mmsg" className="mb-1 block text-sm font-medium">Message</label>
            <textarea id="mmsg" value={message} onChange={(e) => setMessage(e.target.value)} rows={3} maxLength={s.maxMessageChars} placeholder={kind === "RECOMMEND" ? "Optional: anything the mentor should consider" : "Ask your question"} className="w-full rounded-md border bg-card p-2 text-sm"
              onKeyDown={(e) => { if (e.key === "Enter" && (e.metaKey || e.ctrlKey)) { e.preventDefault(); void send(); } }} /></div>
          <div className="flex flex-wrap items-center gap-3">
            <Button variant="primary" disabled={!s.enabled || ask.isPending || (def.problem && !slug)} onClick={() => void send()}>{ask.isPending ? <Loader2 className="animate-spin" /> : <Send />}Send</Button>
            <span className="text-xs text-muted-foreground tnum">{Math.max(0, s.dailyLimit - s.usedToday - 0)} of {s.dailyLimit} questions left today</span>
            {slug && <Link href={`/workspace/${slug}`} className="text-xs text-accent underline">Open in workspace</Link>}
          </div>
        </CardBody></Card>
      </section>
    </div>
  );
}

export default function MentorPage() {
  usePageTitle("AI Mentor");
  return (<RequireAuth><PageHeader title="AI Mentor" description="Hints, code review, dry runs and interview practice. Advisory only." /><Suspense fallback={<Skeleton className="h-64" />}><Chat /></Suspense></RequireAuth>);
}
