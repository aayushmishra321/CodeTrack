"use client";
import { BookOpen, Loader2, Send, Sparkles, Trash2, X } from "lucide-react";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { MiniMarkdown } from "@/components/app/mini-markdown";
import { Button } from "@/components/ui/button";
import { Card, CardBody } from "@/components/ui/card";
import { Field, Select } from "@/components/ui/input";
import { Skeleton } from "@/components/ui/skeleton";
import { ErrorState } from "@/components/ui/states";
import { NOTE_HREF, useAskLibrary, useAskStatus, type AskReply, type AskTurn } from "@/lib/library-ask";
import { cn } from "@/lib/utils";

const EXAMPLES = [
  { label: "What are the four conditions for a deadlock?", lang: "English" },
  { label: "Paging aur segmentation me kya difference hai?", lang: "Hinglish" },
  { label: "TCP three-way handshake simple Hinglish me samjhao", lang: "Hinglish" },
  { label: "Normalization kya hota hai? Example ke saath batao", lang: "Hinglish" },
  { label: "Explain consistent hashing with an example", lang: "English" },
  { label: "CAP theorem ko Hindi me samjhao", lang: "Hindi" },
];
const LANGS = [{ id: "auto", label: "Same as my question", ask: "" }, { id: "en", label: "English", ask: "Please answer in English." }, { id: "hinglish", label: "Hinglish", ask: "Please answer in Hinglish (Hindi in Roman letters)." }, { id: "hi", label: "Hindi (देवनागरी)", ask: "Please answer in Hindi (Devanagari script)." }];

type Entry = { q: string; reply?: AskReply };

/** Chat with the Study Library: answers come only from the notes, with numbered sources. Nothing is saved; the conversation lives on this page. */
export function LibraryAsk() {
  const sp = useSearchParams();
  const status = useAskStatus();
  const ask = useAskLibrary();
  const noteParam = sp.get("note");
  const [focus, setFocus] = useState<{ href: string; title: string } | null>(noteParam && NOTE_HREF.test(noteParam) ? { href: noteParam, title: sp.get("title")?.slice(0, 80) || noteParam.split("/").pop()!.replace(/-/g, " ") } : null);
  const [entries, setEntries] = useState<Entry[]>([]);
  const [text, setText] = useState("");
  const [lang, setLang] = useState("auto");
  const end = useRef<HTMLDivElement>(null);
  const s = status.data;

  useEffect(() => { end.current?.scrollIntoView({ block: "end" }); }, [entries.length, ask.isPending]);

  function send(question = text) {
    const q = question.trim();
    if (!q || ask.isPending) return;
    const suffix = LANGS.find((l) => l.id === lang)?.ask;
    const history: AskTurn[] = entries.flatMap((e) => (e.reply ? [{ role: "user" as const, text: e.q }, { role: "assistant" as const, text: e.reply.answer }] : []));
    setEntries((p) => [...p, { q }]); setText("");
    ask.mutate({ question: suffix ? `${q}\n\n${suffix}` : q, history, focus: focus?.href }, {
      onSuccess: (reply) => setEntries((p) => p.map((e, i) => (i === p.length - 1 ? { ...e, reply } : e))),
      onError: () => setEntries((p) => p.slice(0, -1)), // drop the unanswered question; the toast explains why
    });
  }

  if (status.isLoading) return <Skeleton className="h-64" />;
  if (status.error || !s) return <ErrorState error={status.error} retry={() => status.refetch()} />;

  return (
    <div className="mx-auto max-w-3xl space-y-4">
      {!s.enabled && (
        <div role="status" className="rounded-xl border border-medium bg-medium-soft p-4 text-sm">
          <p className="font-medium">Ask the library is not configured on this server.</p>
          <p className="mt-1 text-muted-foreground">An administrator needs to set <code className="rounded bg-muted px-1">GEMINI_API_KEY</code> in the backend environment. You can still search and read every note in the <Link href="/library" className="text-accent underline">Study Library</Link>.</p>
        </div>)}
      <p className="rounded-lg border bg-muted/40 px-3 py-2 text-xs text-muted-foreground">AI-generated from the Study Library notes. It can still be wrong: check the numbered sources. Your question, your earlier messages here and the matching note text are sent to Google Gemini; nothing is stored.</p>

      <Card><CardBody className="min-h-48 space-y-4 pt-4">
        {entries.length === 0 ? (
          <div>
            <p className="flex items-center gap-2 text-sm font-medium"><Sparkles className="size-4 text-accent" aria-hidden />Ask anything from the notes, in English, Hinglish or Hindi.</p>
            <p className="mt-1 text-sm text-muted-foreground">Try one of these:</p>
            <ul className="mt-3 grid gap-2 sm:grid-cols-2">
              {EXAMPLES.map((e) => (
                <li key={e.label}><button type="button" disabled={!s.enabled} onClick={() => send(e.label)} className="flex h-full w-full flex-col gap-1 rounded-xl border bg-card px-3 py-2 text-left text-sm hover:bg-muted disabled:opacity-60">
                  <span>{e.label}</span><span className="text-xs text-muted-foreground">{e.lang}</span></button></li>))}
            </ul>
          </div>
        ) : (
          <ol className="space-y-4" aria-live="polite">
            {entries.map((e, i) => (
              <li key={i} className="space-y-3">
                <div className="ml-8 rounded-lg bg-accent-soft px-3 py-2 text-sm"><div className="mb-1 text-xs font-medium text-muted-foreground">You</div><p className="whitespace-pre-wrap break-words">{e.q}</p></div>
                {e.reply ? (
                  <div className="mr-8 rounded-lg border bg-card px-3 py-2 text-sm">
                    <div className="mb-1 flex flex-wrap items-center gap-1.5 text-xs font-medium text-muted-foreground"><Sparkles className="size-3" aria-hidden />Library assistant <span className="rounded bg-muted px-1">AI</span>
                      {!e.reply.grounded && <span className="rounded bg-medium-soft px-1.5 text-foreground">Not found in the library</span>}</div>
                    <MiniMarkdown text={e.reply.answer} />
                    {e.reply.sources.length > 0 && (
                      <div className="mt-3 border-t pt-2">
                        <p className="mb-1 flex items-center gap-1.5 text-xs font-medium text-muted-foreground"><BookOpen className="size-3" aria-hidden />Sources from the library</p>
                        <ul className="space-y-0.5 text-xs">{e.reply.sources.map((src) => (
                          <li key={src.href}><Link href={src.href} className="text-accent underline underline-offset-2"><span className="tnum">[{src.n}]</span> {src.title}</Link> <span className="text-muted-foreground">· {src.subject} · {src.section}{src.heading ? ` · ${src.heading}` : ""}</span></li>))}</ul>
                      </div>)}
                  </div>
                ) : <div className="mr-8 flex items-center gap-2 text-sm text-muted-foreground" role="status"><Loader2 className="size-4 animate-spin" aria-hidden />Searching the notes…</div>}
              </li>))}
          </ol>)}
        <div ref={end} />
      </CardBody></Card>

      <Card><CardBody className="space-y-3 pt-4">
        {focus && (
          <p className="inline-flex max-w-full items-center gap-2 rounded-full border bg-accent-soft px-3 py-1 text-xs">
            <BookOpen className="size-3.5 shrink-0 text-accent" aria-hidden /><span className="truncate">Focused on: <strong>{focus.title}</strong></span>
            <button type="button" aria-label="Remove focus on this note" onClick={() => setFocus(null)} className="rounded p-0.5 hover:bg-muted"><X className="size-3" aria-hidden /></button>
          </p>)}
        <div>
          <label htmlFor="ask-q" className="mb-1 block text-sm font-medium">Your question</label>
          <textarea id="ask-q" value={text} onChange={(e) => setText(e.target.value)} rows={3} maxLength={s.maxQuestionChars} placeholder="For example: deadlock kya hota hai? / Explain paging with an example"
            className="w-full rounded-lg border bg-card px-3 py-2 text-sm focus-visible:outline-2 focus-visible:outline-offset-2"
            onKeyDown={(e) => { if (e.key === "Enter" && (e.metaKey || e.ctrlKey)) { e.preventDefault(); send(); } }} />
        </div>
        <div className="flex flex-wrap items-end gap-3">
          <Field label="Answer language" htmlFor="ask-lang"><Select id="ask-lang" value={lang} onChange={(e) => setLang(e.target.value)} className="w-52">{LANGS.map((l) => <option key={l.id} value={l.id}>{l.label}</option>)}</Select></Field>
          <Button variant="primary" disabled={!s.enabled || ask.isPending || !text.trim()} onClick={() => send()}>{ask.isPending ? <Loader2 className="animate-spin" /> : <Send />}Ask</Button>
          {entries.length > 0 && <Button variant="ghost" onClick={() => setEntries([])}><Trash2 />Clear chat</Button>}
          <span className={cn("ml-auto text-xs tnum", s.dailyLimit - s.usedToday <= 3 ? "text-foreground" : "text-muted-foreground")}>{Math.max(0, s.dailyLimit - s.usedToday)} of {s.dailyLimit} AI questions left today (shared with the AI mentor)</span>
        </div>
      </CardBody></Card>
    </div>
  );
}
