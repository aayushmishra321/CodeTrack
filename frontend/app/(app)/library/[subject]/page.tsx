import type { Metadata } from "next";
import Link from "next/link";
import { notFound } from "next/navigation";
import { LibrarySubject } from "@/components/app/library-subject";
import { PageHeader } from "@/components/ui/misc";
import { countNotes, getSubject, getSubjects, noteHref, noteKey } from "@/lib/library";

export const dynamicParams = false;
export function generateStaticParams() { return getSubjects().map((s) => ({ subject: s.slug })); }
export async function generateMetadata({ params }: { params: Promise<{ subject: string }> }): Promise<Metadata> {
  const s = getSubject((await params).subject);
  return { title: s ? `${s.title} · Study Library · CodeTrack` : "Study Library · CodeTrack" };
}

export default async function SubjectPage({ params }: { params: Promise<{ subject: string }> }) {
  const subject = getSubject((await params).subject);
  if (!subject) notFound();
  const sections = subject.sections.map((sec) => ({
    slug: sec.slug, title: sec.title, blurb: sec.blurb,
    notes: sec.notes.map((n) => ({ slug: n.slug, href: noteHref(subject.slug, sec.slug, n.slug), key: noteKey(subject.slug, sec.slug, n), title: n.title, summary: n.summary, minutes: n.minutes, number: n.number, group: n.group,
      find: [n.title, n.group ?? "", n.summary].join(" ").toLowerCase() })),
  }));
  return (
    <>
      <nav aria-label="Breadcrumb" className="mb-3 text-sm text-muted-foreground"><Link href="/library" className="hover:underline">Study Library</Link> <span aria-hidden>/</span> {subject.title}</nav>
      <PageHeader title={subject.title} description={`${countNotes(subject)} notes. ${subject.blurb}`} />
      <LibrarySubject sections={sections} />
    </>
  );
}
