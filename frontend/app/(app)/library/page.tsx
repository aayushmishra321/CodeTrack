import { Layers, Scale, Sparkles } from "lucide-react";
import type { Metadata } from "next";
import Link from "next/link";
import { LibraryHome } from "@/components/app/library-home";
import { PageHeader } from "@/components/ui/misc";
import { countNotes, getSubjects, noteKey } from "@/lib/library";

export const metadata: Metadata = { title: "Study Library · CodeTrack" };

export default function LibraryPage() {
  const subjects = getSubjects();
  const cards = subjects.map((s) => ({
    slug: s.slug, title: s.title, icon: s.icon, blurb: s.blurb, total: countNotes(s), sections: s.sections.map((x) => x.title),
    keys: s.sections.flatMap((sec) => sec.notes.map((n) => noteKey(s.slug, sec.slug, n))),
  }));
  const total = cards.reduce((n, c) => n + c.total, 0);
  return (
    <>
      <PageHeader title="Study Library" description={`${total} notes across ${subjects.length} subjects: core CS, system design and low-level design, organised by subject and topic.`}
        actions={<div className="flex flex-wrap items-center gap-4">
          <Link href="/library/ask" className="btn-3d inline-flex items-center gap-2 rounded-xl px-4 py-2 text-sm font-medium"><Sparkles className="size-4" aria-hidden />Ask the library (AI)</Link>
          <Link href="/library/quiz" className="inline-flex items-center gap-2 rounded-xl border bg-card px-4 py-2 text-sm font-medium hover:bg-muted"><Layers className="size-4" aria-hidden />Interview quiz</Link>
          <Link href="/library/sources" className="inline-flex items-center gap-2 text-sm font-medium text-accent hover:underline"><Scale className="size-4" aria-hidden />Sources &amp; licences</Link></div>} />
      <LibraryHome subjects={cards} />
    </>
  );
}
