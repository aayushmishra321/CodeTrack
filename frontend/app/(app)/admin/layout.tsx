"use client";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { PageHeader } from "@/components/ui/misc";
import { EmptyState } from "@/components/ui/states";
import { RequireAuth, useAuth } from "@/lib/auth";
import { cn } from "@/lib/utils";

const TABS = [["/admin", "Overview"], ["/admin/users", "Users"], ["/admin/audit", "Audit log"], ["/admin/practice", "Native problems"], ["/admin/imports", "Dataset imports"]] as const;

function Gate({ children }: { children: React.ReactNode }) {
  const { user } = useAuth();
  const path = usePathname();
  if (!user?.roles.includes("ADMIN")) return <EmptyState title="Administrators only">Your account does not have access to this area.</EmptyState>;
  return (
    <>
      <PageHeader title="Administration" description="Every change made here is written to the audit log." />
      <nav aria-label="Admin sections" className="mb-4 flex flex-wrap gap-1 border-b">
        {TABS.map(([href, label]) => (<Link key={href} href={href} aria-current={path === href ? "page" : undefined} className={cn("-mb-px border-b-2 px-3 py-2 text-sm", path === href ? "border-accent font-medium text-accent" : "border-transparent text-muted-foreground hover:text-foreground")}>{label}</Link>))}
      </nav>
      {children}
    </>
  );
}
export default function AdminLayout({ children }: { children: React.ReactNode }) { return <RequireAuth><Gate>{children}</Gate></RequireAuth>; }
