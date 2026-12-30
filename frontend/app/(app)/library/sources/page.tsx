import type { Metadata } from "next";
import Link from "next/link";
import { Card, CardBody, CardHeader } from "@/components/ui/card";
import { PageHeader } from "@/components/ui/misc";
import { getNotBundled, getSources, getSubjects } from "@/lib/library";

export const metadata: Metadata = { title: "Sources & licences · Study Library · CodeTrack" };

export default function SourcesPage() {
  const subjects = getSubjects();
  const used = (id: string) => subjects.map((s) => ({ s, n: s.sections.reduce((c, sec) => c + sec.notes.filter((x) => x.source === id).length, 0) })).filter((x) => x.n > 0);
  return (
    <>
      <nav aria-label="Breadcrumb" className="mb-3 text-sm text-muted-foreground"><Link href="/library" className="hover:underline">Study Library</Link> <span aria-hidden>/</span> Sources</nav>
      <PageHeader title="Sources & licences" description="Every note in the library comes from an open repository. Each note links back to its original file. The notes were reformatted (split, re-ordered, images optimised) but the wording is the authors'." />
      <div className="grid gap-4 lg:grid-cols-2">
        {getSources().map((s) => (
          <Card key={s.id}>
            <CardHeader title={<a href={s.url} target="_blank" rel="noopener noreferrer" className="hover:underline">{s.name}</a>} description={`by ${s.author}`} />
            <CardBody className="space-y-2 text-sm">
              <p><span className="rounded-full bg-accent-soft px-2.5 py-0.5 text-xs font-medium text-accent">{s.licenseUrl ? <a href={s.licenseUrl} target="_blank" rel="noopener noreferrer" className="hover:underline">{s.license}</a> : s.license}</span></p>
              <p className="text-muted-foreground">{s.copyright}</p>
              <p className="text-muted-foreground">Used in: {used(s.id).map(({ s: sub, n }) => `${sub.title} (${n})`).join(", ")}</p>
            </CardBody>
          </Card>
        ))}
      </div>
      <Card className="mt-8">
        <CardHeader title="Left out on purpose" description="Good notes, but their licence does not let this project republish them. Read them at the original repository." />
        <CardBody>
          <ul className="space-y-2 text-sm">
            {getNotBundled().map((n) => (
              <li key={n.name}><a href={n.url} target="_blank" rel="noopener noreferrer" className="font-medium text-accent underline underline-offset-4">{n.name}</a> by {n.author}. <span className="text-muted-foreground">{n.why}</span></li>
            ))}
          </ul>
        </CardBody>
      </Card>
      <p className="mt-6 text-xs text-muted-foreground">Full licence texts for every bundled source are kept in <code>frontend/content/library/licenses/</code>. The system-design chapter summaries follow <em>System Design Interview – An Insider&apos;s Guide</em> (Alex Xu); the book&apos;s diagrams belong to its authors.</p>
    </>
  );
}
