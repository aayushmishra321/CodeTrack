"use client";
import { useMutation, useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { toast } from "sonner";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardBody, CardHeader } from "@/components/ui/card";
import { Field, Input } from "@/components/ui/input";
import { PageHeader } from "@/components/ui/misc";
import { MultiSelect } from "@/components/ui/multi-select";
import { api } from "@/lib/api";
import { RequireAuth, useAuth } from "@/lib/auth";
import { useAllCompanies } from "@/lib/hooks";
import { Avatar } from "@/components/app/avatar";
import type { Profile } from "@/lib/types";
import { usePageTitle } from "@/lib/use-title";

function ProfileForm({ user }: { user: Profile }) {
  const { reload } = useAuth();
  const companies = useAllCompanies();
  const [name, setName] = useState(user.displayName);
  const [avatar, setAvatar] = useState(user.avatarUrl ?? "");
  const [targets, setTargets] = useState(user.targetCompanies);
  const summary = useQuery({ queryKey: ["progress-summary"], queryFn: () => api<Record<string, number>>("/progress/summary") });
  const save = useMutation({
    mutationFn: () => api("/users/me", { method: "PATCH", body: { displayName: name, ...(avatar ? { avatarUrl: avatar } : {}), targetCompanies: targets } }),
    onSuccess: async () => { await reload(); toast.success("Profile saved"); }, onError: (e) => toast.error(e.message),
  });
  const resend = useMutation({ mutationFn: () => api("/users/me/resend-verification", { method: "POST" }), onSuccess: () => toast.success("If your email is unverified, a new link was sent"), onError: (e) => toast.error(e.message) });
  const names = new Map((companies.data ?? []).map((c) => [c.slug, c.name]));
  return (
    <div className="grid gap-4 lg:grid-cols-3">
      <Card className="lg:col-span-2">
        <CardHeader title="Profile" />
        <CardBody>
          <form className="space-y-4" onSubmit={(e) => { e.preventDefault(); save.mutate(); }}>
            <div className="flex items-center gap-3">
              <Avatar src={user.avatarUrl} name={user.displayName} className="size-14 text-lg" />
              <div className="min-w-0"><p className="truncate font-medium">{user.displayName}</p><p className="truncate text-sm text-muted-foreground">{user.email}</p>
                {user.provider === "AUTH0" && <p className="text-xs text-muted-foreground">Signed in with Google</p>}</div>
            </div>
            <Field label="Name" htmlFor="name"><Input id="name" value={name} onChange={(e) => setName(e.target.value)} maxLength={80} required /></Field>
            <Field label="Profile picture URL" htmlFor="avatar" hint="An https image link. File upload is not available yet."><Input id="avatar" type="url" value={avatar} onChange={(e) => setAvatar(e.target.value)} placeholder="https://…" /></Field>
            <div className="space-y-1.5"><span className="text-sm font-medium">Target companies</span>
              <div className="flex flex-wrap items-center gap-2">
                <MultiSelect label="Choose companies" loading={companies.isLoading} value={targets} onChange={setTargets} options={(companies.data ?? []).map((c) => ({ value: c.slug, label: c.name, hint: String(c.totalProblems) }))} />
                {targets.map((t) => <Badge key={t}>{names.get(t) ?? t}</Badge>)}
              </div>
              <p className="text-xs text-muted-foreground">Used for recommendations and company progress on your overview. Up to 20.</p></div>
            <Button type="submit" variant="primary" disabled={save.isPending || targets.length > 20}>Save profile</Button>
          </form>
        </CardBody>
      </Card>
      <div className="space-y-4">
        <Card><CardHeader title="Account" /><CardBody className="space-y-2 text-sm">
          <p className="break-all">{user.email}</p>
          {user.emailVerified ? <Badge className="bg-easy-soft text-easy">Email verified</Badge> : <div className="space-y-2"><Badge className="bg-medium-soft text-medium">Email not verified</Badge><div><Button size="sm" onClick={() => resend.mutate()} disabled={resend.isPending}>Resend verification</Button></div></div>}
        </CardBody></Card>
        <Card><CardHeader title="Your progress" /><CardBody>
          <dl className="tnum grid grid-cols-2 gap-2 text-sm">{Object.entries(summary.data ?? {}).map(([k, v]) => <div key={k}><dt className="text-xs text-muted-foreground">{k === "SOLVED_TOTAL" ? "Solved (all)" : k.replace("_", " ").toLowerCase()}</dt><dd className="text-lg font-semibold">{v}</dd></div>)}</dl>
        </CardBody></Card>
      </div>
    </div>
  );
}

export default function ProfilePage() {
  usePageTitle("Profile");
  const { user } = useAuth();
  return <RequireAuth><PageHeader title="Profile" />{user && <ProfileForm key={user.id} user={user} />}</RequireAuth>;
}
