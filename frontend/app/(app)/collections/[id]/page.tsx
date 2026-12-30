"use client";
import { ArrowLeft } from "lucide-react";
import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import { ProblemLine } from "@/components/app/problem-line";
import { Button } from "@/components/ui/button";
import { Card, CardBody } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { EmptyState, ErrorState } from "@/components/ui/states";
import { RequireAuth } from "@/lib/auth";
import { useCollection, useCollectionActions } from "@/lib/study";
import { usePageTitle } from "@/lib/use-title";

function View({ id }: { id: string }) {
  const router = useRouter();
  const q = useCollection(id);
  const { remove, del } = useCollectionActions();
  usePageTitle(q.data?.collection.name);
  if (q.isLoading) return <Skeleton className="h-48" />;
  if (q.error) return <ErrorState error={q.error} retry={() => q.refetch()} />;
  const { collection: c, problems } = q.data!;
  return (
    <>
      <Link href="/notes?tab=collections" className="mb-3 inline-flex items-center gap-1 text-sm text-muted-foreground hover:text-foreground"><ArrowLeft className="size-4" aria-hidden />All collections</Link>
      <div className="mb-6 flex flex-wrap items-end justify-between gap-3"><div><h1 className="text-2xl font-semibold tracking-tight">{c.name}</h1>{c.description && <p className="mt-1 text-sm text-muted-foreground">{c.description}</p>}</div>
        <Button variant="danger" disabled={del.isPending} onClick={() => { if (window.confirm(`Delete the collection "${c.name}"? The problems themselves are not affected.`)) del.mutate(c.id, { onSuccess: () => router.push("/notes?tab=collections") }); }}>Delete collection</Button></div>
      <Card><CardBody className="pt-2">{problems.length === 0 ? <div className="pt-3"><EmptyState title="This collection is empty">Open any problem and use &ldquo;Collections&rdquo; to add it here.</EmptyState></div> : (
        <ul className="divide-y">{problems.map((p) => <ProblemLine key={p.slug} slug={p.slug} title={p.title} difficulty={p.difficulty} status={p.status}><Button size="sm" variant="ghost" aria-label={`Remove ${p.title} from collection`} onClick={() => remove.mutate({ id: c.id, slug: p.slug })}>Remove</Button></ProblemLine>)}</ul>)}</CardBody></Card>
    </>
  );
}

export default function CollectionPage() { const { id } = useParams<{ id: string }>(); return <RequireAuth><View id={id} /></RequireAuth>; }
