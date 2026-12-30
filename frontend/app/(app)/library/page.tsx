import { Scale } from "lucide-react";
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
        actions={<Link href="/library/sources" className="inline-flex items-center gap-2 text-sm font-medium text-accent hover:underline"><Scale className="size-4" aria-hidden />Sources &amp; licences</Link>} />
      <LibraryHome subjects={cards} />
    </>
  );
}
