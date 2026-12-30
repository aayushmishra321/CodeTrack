import { AlertTriangle, Inbox } from "lucide-react";
import { Button } from "./button";

export function EmptyState({ title, children, action }: { title: string; children?: React.ReactNode; action?: React.ReactNode }) {
  return (
    <div className="flex flex-col items-center gap-2 rounded-xl border border-dashed px-6 py-12 text-center">
      <Inbox className="size-8 text-muted-foreground" aria-hidden />
      <h3 className="font-semibold">{title}</h3>
      {children && <p className="max-w-md text-sm text-muted-foreground">{children}</p>}
      {action}
    </div>
  );
}

export function ErrorState({ error, retry }: { error: unknown; retry?: () => void }) {
  const msg = error instanceof Error ? error.message : "Something went wrong";
  return (
    <div role="alert" className="flex flex-col items-center gap-2 rounded-xl border border-danger/40 bg-hard-soft px-6 py-10 text-center">
      <AlertTriangle className="size-8 text-danger" aria-hidden />
      <h3 className="font-semibold">Couldn&apos;t load this</h3>
      <p className="max-w-md text-sm text-muted-foreground">{msg}</p>
      {retry && <Button onClick={retry} size="sm">Try again</Button>}
    </div>
  );
}
