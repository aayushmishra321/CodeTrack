import { ArrowLeft, ArrowRight, Clock, ExternalLink, Layers, ListTree, Sparkles } from "lucide-react";
import type { Metadata } from "next";
import Link from "next/link";
import { notFound } from "next/navigation";
import { MarkdownDoc } from "@/components/app/markdown-doc";
import { ReadButton } from "@/components/app/library-read-button";
import { Card } from "@/components/ui/card";
import { allNoteParams, getNote, noteHref, noteKey, noteQuestionCount } from "@/lib/library";

type P = { subject: string; section: string; slug: string };
export const dynamicParams = false;
export function generateStaticParams() { return allNoteParams(); }
export async function generateMetadata({ params }: { params: Promise<P> }): Promise<Metadata> {
  const { subject, section, slug } = await params;
  const f = getNote(subject, section, slug);
  return { title: f ? `${f.note.title} · ${f.subject.title} · CodeTrack` : "Study Library · CodeTrack" };
}

export default async function NotePage({ params }: { params: Promise<P> }) {
  const { subject: sub, section: sec, slug } = await params;
  const found = getNote(sub, sec, slug);
  if (!found) notFound();
  const { subject, section, note, body, headings, prev, next, source } = found;
  const questions = noteQuestionCount(subject.slug, section.slug, note.slug);
  return (
    <div className="grid gap-8 xl:grid-cols-[minmax(0,1fr)_16rem]">
      <article className="min-w-0">
        <nav aria-label="Breadcrumb" className="mb-4 text-sm text-muted-foreground">
          <Link href="/library" className="hover:underline">Study Library</Link> <span aria-hidden>/</span> <Link href={`/library/${subject.slug}`} className="hover:underline">{subject.title}</Link> <span aria-hidden>/</span> {section.title}{note.group ? <> <span aria-hidden>/</span> {note.group}</> : null}
        </nav>
        <Card className="mb-6 flex flex-wrap items-center justify-between gap-3 p-4">
          <p className="flex flex-wrap items-center gap-3 text-sm text-muted-foreground">
            {note.number ? <span className="rounded-full bg-accent-soft px-2.5 py-0.5 font-medium text-accent">Chapter {note.number}</span> : <span className="rounded-full bg-accent-soft px-2.5 py-0.5 font-medium text-accent">{section.title}</span>}
            <span className="inline-flex items-center gap-1"><Clock className="size-3.5" aria-hidden />{note.minutes} min read</span>
          </p>
          <div className="flex flex-wrap items-center gap-2">
            <Link href={`/library/ask?note=${noteHref(subject.slug, section.slug, note.slug)}&title=${encodeURIComponent(note.title)}`} className="inline-flex items-center gap-2 rounded-xl border bg-card px-3.5 py-2 text-sm font-medium hover:bg-muted"><Sparkles className="size-4 text-accent" aria-hidden />Ask AI about this note</Link>
            {questions > 0 && <Link href={`/library/quiz?note=${noteHref(subject.slug, section.slug, note.slug)}&title=${encodeURIComponent(note.title)}`} className="inline-flex items-center gap-2 rounded-xl border bg-card px-3.5 py-2 text-sm font-medium hover:bg-muted"><Layers className="size-4" aria-hidden />Quiz yourself ({questions})</Link>}
            <ReadButton slug={noteKey(subject.slug, section.slug, note)} />
          </div>
        </Card>
        <Card className="p-6 sm:p-8">
          <h1 className="mb-5 text-3xl font-semibold tracking-tight">{note.title}</h1>
          <MarkdownDoc source={body} math={note.math} />
        </Card>
        {source && (
          <p className="mt-4 rounded-xl border bg-card px-4 py-3 text-xs leading-5 text-muted-foreground">
            Source: <a className="font-medium text-accent underline underline-offset-2" href={note.origin} target="_blank" rel="noopener noreferrer">{source.name}</a> by {source.author}.{" "}
            {source.licenseUrl ? <>Licence: <a className="underline underline-offset-2" href={source.licenseUrl} target="_blank" rel="noopener noreferrer">{source.license}</a>. </> : null}
            Reformatted for CodeTrack. <Link href="/library/sources" className="underline underline-offset-2">All sources</Link> <ExternalLink className="ml-0.5 inline size-3" aria-hidden />
          </p>
        )}
        <div className="mt-6 flex flex-wrap items-center justify-between gap-3">
          {prev ? <Link href={prev.href} className="inline-flex items-center gap-2 text-sm font-medium text-accent hover:underline"><ArrowLeft className="size-4" aria-hidden />{prev.title}</Link> : <span />}
          {next && <Link href={next.href} className="inline-flex items-center gap-2 text-sm font-medium text-accent hover:underline">{next.title}<ArrowRight className="size-4" aria-hidden /></Link>}
        </div>
      </article>
      <aside className="hidden xl:block" aria-label="On this page">
        <div className="sticky top-24 max-h-[calc(100vh-8rem)] overflow-y-auto rounded-2xl border bg-card p-4 text-sm shadow-[var(--depth)]">
          <p className="mb-2 flex items-center gap-2 font-semibold"><ListTree className="size-4" aria-hidden />On this page</p>
          <ul className="space-y-1">
            {headings.map((h) => (
              <li key={h.id} className={h.level === 3 ? "pl-3" : ""}><a href={`#${h.id}`} className="block truncate rounded px-1 py-0.5 text-muted-foreground hover:bg-muted hover:text-foreground">{h.text}</a></li>
            ))}
          </ul>
        </div>
      </aside>
    </div>
  );
}
