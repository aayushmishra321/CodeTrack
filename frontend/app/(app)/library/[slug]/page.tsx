import { ArrowLeft, ArrowRight, Clock, ListTree } from "lucide-react";
import type { Metadata } from "next";
import Link from "next/link";
import { notFound } from "next/navigation";
import { MarkdownDoc } from "@/components/app/markdown-doc";
import { ReadButton } from "@/components/app/library-read-button";
import { Card } from "@/components/ui/card";
import { getChapter, getChapters } from "@/lib/library";

export const dynamicParams = false;
export function generateStaticParams() { return getChapters().map((c) => ({ slug: c.slug })); }
export async function generateMetadata({ params }: { params: Promise<{ slug: string }> }): Promise<Metadata> {
  const c = getChapter((await params).slug);
  return { title: c ? `${c.chapter.title} · Study Library · CodeTrack` : "Study Library · CodeTrack" };
}

export default async function ChapterPage({ params }: { params: Promise<{ slug: string }> }) {
  const { slug } = await params;
  const found = getChapter(slug);
  if (!found) notFound();
  const { chapter, body } = found;
  const all = getChapters();
  const i = all.findIndex((c) => c.slug === slug);
  const prev = all[i - 1], next = all[i + 1];
  return (
    <div className="grid gap-8 xl:grid-cols-[minmax(0,1fr)_16rem]">
      <article className="min-w-0">
        <nav aria-label="Breadcrumb" className="mb-4 text-sm text-muted-foreground"><Link href="/library" className="hover:underline">Study Library</Link> <span aria-hidden>/</span> {chapter.group}</nav>
        <Card className="mb-6 flex flex-wrap items-center justify-between gap-3 p-4">
          <p className="flex items-center gap-3 text-sm text-muted-foreground"><span className="rounded-full bg-accent-soft px-2.5 py-0.5 font-medium text-accent">Chapter {chapter.number}</span><span className="inline-flex items-center gap-1"><Clock className="size-3.5" aria-hidden />{chapter.minutes} min read</span></p>
          <ReadButton slug={slug} />
        </Card>
        <Card className="p-6 sm:p-8"><MarkdownDoc source={body} chapter={slug} /></Card>
        <div className="mt-6 flex flex-wrap items-center justify-between gap-3">
          {prev ? <Link href={`/library/${prev.slug}`} className="inline-flex items-center gap-2 text-sm font-medium text-accent hover:underline"><ArrowLeft className="size-4" aria-hidden />{prev.title}</Link> : <span />}
          {next && <Link href={`/library/${next.slug}`} className="inline-flex items-center gap-2 text-sm font-medium text-accent hover:underline">{next.title}<ArrowRight className="size-4" aria-hidden /></Link>}
        </div>
      </article>
      <aside className="hidden xl:block" aria-label="On this page">
        <div className="sticky top-24 max-h-[calc(100vh-8rem)] overflow-y-auto rounded-2xl border bg-card p-4 text-sm shadow-[var(--depth)]">
          <p className="mb-2 flex items-center gap-2 font-semibold"><ListTree className="size-4" aria-hidden />On this page</p>
          <ul className="space-y-1">
            {chapter.headings.map((h) => (
              <li key={h.id} className={h.level === 3 ? "pl-3" : ""}><a href={`#${h.id}`} className="block truncate rounded px-1 py-0.5 text-muted-foreground hover:bg-muted hover:text-foreground">{h.text}</a></li>
            ))}
          </ul>
        </div>
      </aside>
    </div>
  );
}
