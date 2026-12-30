"use client";
import { ArrowLeft, CheckCircle2, CircleAlert, ExternalLink, Loader2, Play, RotateCcw, Send, XCircle } from "lucide-react";
import dynamic from "next/dynamic";
import Link from "next/link";
import { useParams } from "next/navigation";
import { useCallback, useEffect, useRef, useState } from "react";
import { MiniMarkdown } from "@/components/app/mini-markdown";
import { Badge, DifficultyBadge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardBody, CardHeader } from "@/components/ui/card";
import { Select } from "@/components/ui/input";
import { Skeleton } from "@/components/ui/skeleton";
import { EmptyState, ErrorState } from "@/components/ui/states";
import { RequireAuth, useAuth } from "@/lib/auth";
import { useProblem } from "@/lib/hooks";
import { LANGS, STATUS_LABEL, resetDraft, saveDraft, useDrafts, useJudged, usePractice, usePracticeStatus, useRun, useRunSamples, useSubmit,
  type CaseResult, type Lang, type Practice, type RunResult, type SamplesResult, type SubmitResult } from "@/lib/practice";
import { usePageTitle } from "@/lib/use-title";
import { cn } from "@/lib/utils";

const CodeEditor = dynamic(() => import("@/components/app/code-editor"), { ssr: false, loading: () => <Skeleton className="h-[420px]" /> });

const SCRATCH: Record<Lang, string> = {
  python: "import sys\n\n# Read from standard input, print to standard output.\ndata = sys.stdin.read().split()\nprint(len(data))\n",
  java: "import java.util.*;\n\npublic class Main {\n    public static void main(String[] args) {\n        Scanner sc = new Scanner(System.in);\n        int count = 0;\n        while (sc.hasNext()) { sc.next(); count++; }\n        System.out.println(count);\n    }\n}\n",
  cpp: "#include <bits/stdc++.h>\nusing namespace std;\n\nint main() {\n    string w; int count = 0;\n    while (cin >> w) count++;\n    cout << count << endl;\n    return 0;\n}\n",
  javascript: "const data = require(\"fs\").readFileSync(0, \"utf8\").split(/\\s+/).filter(Boolean);\nconsole.log(data.length);\n",
};

const tone = (s: string) => (s === "ACCEPTED" || s === "PASSED" || s === "OK" ? "text-easy" : "text-danger");
const mem = (kb?: number) => (kb == null ? "–" : kb >= 1024 ? `${(kb / 1024).toFixed(1)} MB` : `${kb} KB`);

function Pre({ children, label }: { children: string; label?: string }) {
  return <pre aria-label={label} className="max-h-48 overflow-auto whitespace-pre-wrap break-words rounded-md bg-muted p-2 font-mono text-xs">{children || " "}</pre>;
}

function CaseView({ c }: { c: CaseResult }) {
  return (
    <li className="rounded-md border p-3">
      <div className="flex flex-wrap items-center gap-2 text-sm">
        {c.verdict === "PASSED" ? <CheckCircle2 className="size-4 text-easy" aria-hidden /> : <XCircle className="size-4 text-danger" aria-hidden />}
        <span className={cn("font-medium", tone(c.verdict))}>Test {c.index}: {STATUS_LABEL[c.verdict]}</span>
        {c.hidden && <Badge>hidden</Badge>}
        <span className="ml-auto text-xs text-muted-foreground">{c.timeMs != null ? `${c.timeMs} ms` : ""} {c.memoryKb ? `· ${mem(c.memoryKb)}` : ""}</span>
      </div>
      {c.verdict !== "PASSED" && !c.hidden && (
        <div className="mt-2 grid gap-2 sm:grid-cols-3">
          <div><p className="mb-1 text-xs text-muted-foreground">Input</p><Pre>{c.input ?? ""}</Pre></div>
          <div><p className="mb-1 text-xs text-muted-foreground">Expected</p><Pre>{c.expected ?? ""}</Pre></div>
          <div><p className="mb-1 text-xs text-muted-foreground">Your output</p><Pre>{c.actual ?? ""}</Pre></div>
        </div>)}
      {c.message && <div className="mt-2"><p className="mb-1 text-xs text-muted-foreground">Message</p><Pre>{c.message}</Pre></div>}
    </li>
  );
}

type Output = { kind: "run"; r: RunResult } | { kind: "samples"; r: SamplesResult } | { kind: "submit"; r: SubmitResult } | null;

function Results({ out }: { out: Output }) {
  if (!out) return <p className="text-sm text-muted-foreground">Run your code to see the output here. <kbd className="rounded border px-1 text-xs">Ctrl</kbd>+<kbd className="rounded border px-1 text-xs">Enter</kbd> runs, adding <kbd className="rounded border px-1 text-xs">Shift</kbd> submits.</p>;
  if (out.kind === "run") {
    const r = out.r;
    return (<div className="space-y-2" aria-live="polite">
      <p className={cn("flex items-center gap-2 text-sm font-medium", tone(r.outcome))}>{r.outcome === "OK" ? <CheckCircle2 className="size-4" aria-hidden /> : <XCircle className="size-4" aria-hidden />}{STATUS_LABEL[r.outcome]}
        <span className="text-xs font-normal text-muted-foreground">{r.timeMs != null ? `${r.timeMs} ms` : ""} {r.memoryKb ? `· ${mem(r.memoryKb)}` : ""} · not judged</span></p>
      {r.stdout && <div><p className="mb-1 text-xs text-muted-foreground">Output</p><Pre>{r.stdout}</Pre></div>}
      {r.message && <div><p className="mb-1 text-xs text-muted-foreground">Messages</p><Pre>{r.message}</Pre></div>}
    </div>);
  }
  if (out.kind === "samples") {
    return (<div className="space-y-2" aria-live="polite">
      <p className={cn("text-sm font-medium", out.r.allPassed ? "text-easy" : "text-danger")}>{out.r.allPassed ? "All sample tests passed" : "Some sample tests failed"}<span className="ml-2 text-xs font-normal text-muted-foreground">samples only, not a submission and not verified</span></p>
      <ul className="space-y-2">{out.r.cases.map((c) => <CaseView key={c.index} c={c} />)}</ul></div>);
  }
  const s = out.r;
  return (<div className="space-y-2" aria-live="polite">
    <p className={cn("flex items-center gap-2 text-base font-semibold", tone(s.status))}>{s.status === "ACCEPTED" ? <CheckCircle2 className="size-5" aria-hidden /> : <XCircle className="size-5" aria-hidden />}{STATUS_LABEL[s.status]}
      <Badge className="bg-accent-soft text-accent">Judge-verified</Badge></p>
    <p className="tnum text-sm text-muted-foreground">{s.passed} / {s.total} tests passed{s.status === "ACCEPTED" ? ` · slowest test ${s.runtimeMs ?? "–"} ms · peak memory ${mem(s.memoryKb)}` : ""}</p>
    {s.status === "ACCEPTED" && <p className="text-sm">Saved to your progress as solved (verified).</p>}
    {(s.xpAwarded ?? 0) > 0 && <p className="text-sm font-medium text-accent">+{s.xpAwarded} XP{s.achievements && s.achievements.length > 0 ? ` · Achievement${s.achievements.length > 1 ? "s" : ""}: ${s.achievements.join(", ")}` : ""}</p>}
    {s.failing && <ul><CaseView c={s.failing} /></ul>}
    {s.failing?.hidden && <p className="text-xs text-muted-foreground">Hidden tests never reveal their input or expected output.</p>}
  </div>);
}

function History({ slug }: { slug: string }) {
  const h = useJudged(slug, 10);
  if (h.isLoading) return <Skeleton className="h-20" />;
  const rows = h.data ?? [];
  if (rows.length === 0) return <p className="text-sm text-muted-foreground">No judged submissions yet.</p>;
  return (<ul className="divide-y text-sm">{rows.map((r) => (
    <li key={r.id} className="flex flex-wrap items-center gap-x-3 gap-y-1 py-2">
      <span className={cn("font-medium", tone(r.status))}>{STATUS_LABEL[r.status]}</span>
      <span className="text-muted-foreground">{LANGS.find((l) => l.id === r.language)?.label}</span>
      <span className="tnum text-muted-foreground">{r.testsPassed}/{r.testsTotal} tests</span>
      {r.status === "ACCEPTED" && <span className="tnum text-muted-foreground">{r.runtimeMs ?? "–"} ms · {mem(r.memoryKb)}</span>}
      <span className="ml-auto text-xs text-muted-foreground">{new Date(r.createdAt).toLocaleString(undefined, { dateStyle: "medium", timeStyle: "short" })}</span></li>))}</ul>);
}

function Workbench({ slug, title, practice, initial, executionEnabled }: { slug: string; title: string; practice: Practice | null; initial: Partial<Record<Lang, string>>; executionEnabled: boolean }) {
  const { user } = useAuth();
  const pref = user?.preferences?.preferredLanguage as Lang | undefined;
  const native = practice?.available === true;
  const [lang, setLang] = useState<Lang>(pref && LANGS.some((l) => l.id === pref) ? pref : "python");
  const codes = useRef<Partial<Record<Lang, string>>>({ ...initial });
  const starter = useCallback((l: Lang) => (native ? practice?.starterCode?.[l] : undefined) ?? SCRATCH[l], [native, practice]);
  const [code, setCode] = useState(() => initial[lang] ?? starter(lang));
  const [stdin, setStdin] = useState("");
  const [out, setOut] = useState<Output>(null);
  const [saved, setSaved] = useState<"idle" | "saving" | "saved" | "error">("idle");
  const timer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const run = useRun(), samples = useRunSamples(slug), submit = useSubmit(slug);
  const busy = run.isPending || samples.isPending || submit.isPending;

  const persist = useCallback((l: Lang, c: string) => {
    if (timer.current) clearTimeout(timer.current);
    setSaved("saving");
    timer.current = setTimeout(() => { saveDraft(slug, l, c).then(() => setSaved("saved")).catch(() => setSaved("error")); }, 1200);
  }, [slug]);
  useEffect(() => () => { if (timer.current) clearTimeout(timer.current); }, []);

  const onChange = (c: string) => { setCode(c); codes.current[lang] = c; persist(lang, c); };
  const switchLang = (l: Lang) => {
    if (timer.current) { clearTimeout(timer.current); saveDraft(slug, lang, code).catch(() => {}); }   // flush before switching
    codes.current[lang] = code; setLang(l); setCode(codes.current[l] ?? starter(l)); setOut(null); setSaved("idle");
  };
  const reset = async () => {
    if (!window.confirm("Discard your code for this language and restore the starting code?")) return;
    if (timer.current) clearTimeout(timer.current);
    try { await resetDraft(slug, lang); } catch { /* nothing saved yet */ }
    delete codes.current[lang]; setCode(starter(lang)); setSaved("idle");
  };

  const doRun = () => { if (busy || !executionEnabled) return;
    if (native && stdin.trim() === "") samples.mutate({ language: lang, code }, { onSuccess: (r) => setOut({ kind: "samples", r }) });
    else run.mutate({ language: lang, code, stdin }, { onSuccess: (r) => setOut({ kind: "run", r }) }); };
  const doSubmit = () => { if (busy || !executionEnabled || !native) return; submit.mutate({ language: lang, code }, { onSuccess: (r) => setOut({ kind: "submit", r }) }); };
  const doRunRef = useRef(doRun), doSubmitRef = useRef(doSubmit);
  useEffect(() => { doRunRef.current = doRun; doSubmitRef.current = doSubmit; });

  return (
    <div className="grid gap-4 lg:grid-cols-2">
      <div role="region" aria-label="Problem statement and history" tabIndex={0} className="space-y-4 rounded-md lg:max-h-[calc(100vh-9rem)] lg:overflow-auto lg:pr-1">
        {native ? (
          <Card><CardBody className="pt-5">
            <MiniMarkdown text={practice!.statementMd ?? ""} />
            {practice!.inputFormatMd && <div className="mt-4"><h3 className="mb-1 text-sm font-semibold uppercase tracking-wide text-muted-foreground">Input and output</h3><MiniMarkdown text={practice!.inputFormatMd} /></div>}
            <h3 className="mb-2 mt-4 text-sm font-semibold uppercase tracking-wide text-muted-foreground">Examples</h3>
            <div className="space-y-3">{practice!.samples?.map((s, i) => (
              <div key={i} className="grid gap-2 sm:grid-cols-2"><div><p className="mb-1 text-xs text-muted-foreground">Input {i + 1}</p><Pre>{s.input}</Pre></div><div><p className="mb-1 text-xs text-muted-foreground">Output {i + 1}</p><Pre>{s.expectedOutput}</Pre></div>
                {s.explanation && <p className="text-xs text-muted-foreground sm:col-span-2">{s.explanation.replace(/`/g, "")}</p>}</div>))}</div>
            <p className="mt-4 text-xs text-muted-foreground">Limits: {(practice!.timeLimitMs ?? 0) / 1000}s and {Math.round((practice!.memoryLimitKb ?? 0) / 1024)} MB per test · {practice!.totalTests} tests (including hidden) · Content: {practice!.license}</p>
          </CardBody></Card>
        ) : (
          <Card><CardHeader title="Scratchpad" description="This problem has no native tests in CodeTrack, so nothing here is judged." />
            <CardBody className="space-y-2 text-sm text-muted-foreground">
              <p>Read the statement on the original site, then write code here and try it on your own input. CodeTrack stores only metadata and links, not statements.</p>
              <p>Use the problem page to record your result yourself; that status stays labelled <strong className="text-foreground">self-reported</strong>.</p>
            </CardBody></Card>)}
        {native && <Card><CardHeader title="Your judged submissions" /><CardBody><History slug={slug} /></CardBody></Card>}
      </div>

      <div className="space-y-3">
        <div className="flex flex-wrap items-center gap-2">
          <Select aria-label="Language" value={lang} onChange={(e) => switchLang(e.target.value as Lang)}>{LANGS.map((l) => <option key={l.id} value={l.id}>{l.label}</option>)}</Select>
          <span className="text-xs text-muted-foreground" aria-live="polite">{saved === "saving" ? "Saving…" : saved === "saved" ? "Draft saved" : saved === "error" ? "Couldn't save draft" : ""}</span>
          <div className="ml-auto flex items-center gap-2">
            <Button size="sm" variant="ghost" onClick={reset} title="Restore starting code"><RotateCcw />Reset</Button>
            <Button size="sm" onClick={doRun} disabled={busy || !executionEnabled}>{busy && !submit.isPending ? <Loader2 className="animate-spin" /> : <Play />}{native && stdin.trim() === "" ? "Run samples" : "Run"}</Button>
            {native && <Button size="sm" variant="primary" onClick={doSubmit} disabled={busy || !executionEnabled}>{submit.isPending ? <Loader2 className="animate-spin" /> : <Send />}Submit</Button>}
          </div>
        </div>
        {!executionEnabled && <p role="status" className="flex items-center gap-2 rounded-md border border-medium/40 bg-medium-soft px-3 py-2 text-xs"><CircleAlert className="size-4 shrink-0" aria-hidden />Code execution is not available on this server. You can still edit; drafts are saved.</p>}
        <div className="h-[420px]">
          <CodeEditor key={`${slug}`} value={code} language={LANGS.find((l) => l.id === lang)!.monaco} onChange={onChange} label={`${LANGS.find((l) => l.id === lang)!.label} code editor for ${title}`}
            onRun={() => doRunRef.current()} onSubmit={() => doSubmitRef.current()} />
        </div>
        <Card><CardBody className="space-y-3 pt-4">
          <div><label htmlFor="stdin" className="mb-1 block text-xs font-medium text-muted-foreground">{native ? "Custom input (leave empty to run the sample tests)" : "Input (standard input)"}</label>
            <textarea id="stdin" value={stdin} onChange={(e) => setStdin(e.target.value)} rows={3} maxLength={20000} spellCheck={false} className="w-full rounded-md border bg-card px-3 py-2 font-mono text-xs" /></div>
          <div className="border-t pt-3">{busy ? <p className="flex items-center gap-2 text-sm text-muted-foreground" role="status"><Loader2 className="size-4 animate-spin" aria-hidden />Running in the sandbox…</p> : <Results out={out} />}</div>
        </CardBody></Card>
      </div>
    </div>
  );
}

function View() {
  const { slug } = useParams<{ slug: string }>();
  const problem = useProblem(slug);
  const practice = usePractice(slug);
  const drafts = useDrafts(slug);
  const status = usePracticeStatus();
  usePageTitle(problem.data ? `${problem.data.title} · Workspace` : "Workspace");

  if (problem.isLoading || practice.isLoading || drafts.isLoading || status.isLoading) return <div className="space-y-4"><Skeleton className="h-12" /><Skeleton className="h-96" /></div>;
  if (problem.isError) return <EmptyState title="Problem not found" action={<Link href="/workspace" className="text-accent underline">Back to the workspace</Link>}>No problem has the address &ldquo;{slug}&rdquo;.</EmptyState>;
  const err = practice.error ?? drafts.error ?? status.error;
  if (err) return <ErrorState error={err} retry={() => { practice.refetch(); drafts.refetch(); status.refetch(); }} />;
  const p = problem.data!;
  const initial: Partial<Record<Lang, string>> = {};
  for (const d of drafts.data ?? []) initial[d.language] = d.code;
  return (
    <>
      <Link href="/workspace" className="mb-3 inline-flex items-center gap-1 text-sm text-muted-foreground hover:text-foreground"><ArrowLeft className="size-4" />Workspace</Link>
      <div className="mb-4 flex flex-wrap items-center gap-3">
        <h1 className="text-xl font-semibold tracking-tight">{p.title}</h1><DifficultyBadge difficulty={p.difficulty} />
        <Badge className={practice.data?.available ? "bg-accent-soft text-accent" : ""}>{practice.data?.available ? "Native · judged" : "Scratchpad · not judged"}</Badge>
        <div className="ml-auto flex gap-2">
          <Button asChild size="sm"><Link href={`/problems/${slug}`}>Problem page</Link></Button>
          <Button asChild size="sm"><Link href={`/mentor?problem=${slug}`}>Ask the mentor</Link></Button>
          {!practice.data?.available && <Button asChild size="sm"><a href={p.url} target="_blank" rel="noopener noreferrer">Original statement<ExternalLink /></a></Button>}
        </div>
      </div>
      <Workbench key={slug} slug={slug} title={p.title} practice={practice.data ?? null} initial={initial} executionEnabled={status.data?.executionEnabled ?? false} />
    </>
  );
}

export default function WorkspaceProblemPage() { return <RequireAuth><View /></RequireAuth>; }
