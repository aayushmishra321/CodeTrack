import type { Metadata } from "next";
import { LibraryIndex } from "@/components/app/library-index";
import { MarkdownDoc } from "@/components/app/markdown-doc";
import { Card, CardBody, CardHeader } from "@/components/ui/card";
import { PageHeader } from "@/components/ui/misc";
import { GROUP_ORDER, getChapters, getResources } from "@/lib/library";

export const metadata: Metadata = { title: "Study Library · CodeTrack" };

export default function LibraryPage() {
  const chapters = getChapters();
  const items = chapters.map((c) => ({ slug: c.slug, number: c.number, title: c.title, group: c.group, summary: c.summary, minutes: c.minutes,
    find: [c.title, c.group, c.summary, ...c.headings.map((h) => h.text)].join(" ").toLowerCase() }));
  const resources = getResources();
  return (
    <>
      <PageHeader title="Study Library" description={`System design notes: ${chapters.length} chapters from scaling basics to payments and stock exchanges.`} />
      <LibraryIndex chapters={items} groups={GROUP_ORDER} />
      {resources && (
        <Card className="mt-10">
          <CardHeader title="Further reading" description="Papers, engineering blogs and docs referenced by the notes." />
          <CardBody><MarkdownDoc source={resources} className="text-sm [&_h3]:mt-5 [&_h3]:text-base" /></CardBody>
        </Card>
      )}
      <p className="mt-6 text-xs text-muted-foreground">These notes summarise <em>System Design Interview – An Insider&apos;s Guide</em> (Vol. 1 &amp; 2, Alex Xu). Diagrams belong to the book&apos;s authors.</p>
    </>
  );
}
