"use client";
import { useState } from "react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardBody } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Pagination } from "@/components/ui/misc";
import { Skeleton } from "@/components/ui/skeleton";
import { EmptyState, ErrorState } from "@/components/ui/states";
import { useAuth } from "@/lib/auth";
import { useAdminUsers, usePatchUser } from "@/lib/phase6";
import { usePageTitle } from "@/lib/use-title";

export default function AdminUsers() {
  usePageTitle("Admin · Users");
  const { user: me } = useAuth();
  const [text, setText] = useState("");
  const [q, setQ] = useState("");
  const [page, setPage] = useState(0);
  const users = useAdminUsers(q, page);
  const patch = usePatchUser();
  const d = users.data;
  const act = (id: number, label: string, body: { enabled?: boolean; admin?: boolean }) => { if (window.confirm(label)) patch.mutate({ id, ...body }); };
  return (
    <Card><CardBody className="pt-4">
      <form onSubmit={(e) => { e.preventDefault(); setQ(text); setPage(0); }} className="mb-3 flex gap-2" role="search">
        <Input aria-label="Search users by email or name" placeholder="Search by email or name" value={text} onChange={(e) => setText(e.target.value)} className="max-w-sm" />
        <Button type="submit">Search</Button>
      </form>
      {users.isLoading ? <Skeleton className="h-48" /> : users.error ? <ErrorState error={users.error} retry={() => users.refetch()} /> : !d || d.items.length === 0 ? <EmptyState title="No users match" /> : (
        <div className="overflow-x-auto"><table className="w-full text-sm"><caption className="sr-only">Users</caption>
          <thead><tr className="border-b text-left text-xs uppercase text-muted-foreground"><th scope="col" className="py-2 pr-3">User</th><th scope="col" className="py-2 pr-3">Status</th><th scope="col" className="py-2 pr-3">Joined</th><th scope="col" className="py-2 pr-3">Last active</th><th scope="col" className="py-2 pr-3 text-right">Judged</th><th scope="col" className="py-2 text-right">Actions</th></tr></thead>
          <tbody>{d.items.map((u) => (
            <tr key={u.id} className="border-b last:border-0">
              <td className="py-2 pr-3"><div className="font-medium">{u.displayName}</div><div className="text-xs text-muted-foreground">{u.email}</div></td>
              <td className="py-2 pr-3"><div className="flex flex-wrap gap-1">{u.admin && <Badge className="bg-accent-soft text-accent">Admin</Badge>}{!u.enabled && <Badge className="bg-hard-soft text-hard">Disabled</Badge>}{!u.emailVerified && <Badge>Unverified</Badge>}</div></td>
              <td className="py-2 pr-3 whitespace-nowrap text-muted-foreground">{new Date(u.createdAt).toLocaleDateString()}</td>
              <td className="py-2 pr-3 whitespace-nowrap text-muted-foreground">{u.lastActivity ? new Date(u.lastActivity).toLocaleDateString() : "–"}</td>
              <td className="tnum py-2 pr-3 text-right">{u.judgedSubmissions}</td>
              <td className="py-2 text-right">{u.id === me?.id ? <span className="text-xs text-muted-foreground">You</span> : (
                <div className="flex justify-end gap-1.5">
                  <Button size="sm" disabled={patch.isPending} onClick={() => act(u.id, `${u.enabled ? "Disable" : "Enable"} ${u.email}?${u.enabled ? " They are signed out and cannot log in." : ""}`, { enabled: !u.enabled })}>{u.enabled ? "Disable" : "Enable"}<span className="sr-only"> {u.email}</span></Button>
                  <Button size="sm" disabled={patch.isPending} onClick={() => act(u.id, `${u.admin ? "Remove admin rights from" : "Make admin:"} ${u.email}?`, { admin: !u.admin })}>{u.admin ? "Remove admin" : "Make admin"}<span className="sr-only"> {u.email}</span></Button></div>)}</td></tr>))}</tbody></table></div>)}
      {d && d.total > d.size && <div className="pt-3"><Pagination page={page} size={d.size} total={d.total} onPage={setPage} /></div>}
    </CardBody></Card>
  );
}
