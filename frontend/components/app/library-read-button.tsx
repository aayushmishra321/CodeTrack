"use client";
import { CheckCircle2, Circle } from "lucide-react";
import { Button } from "@/components/ui/button";
import { useReadChapters } from "@/lib/library-progress";

export function ReadButton({ slug }: { slug: string }) {
  const { read, toggle } = useReadChapters();
  const done = read.has(slug);
  return (
    <Button variant={done ? "soft" : "primary"} aria-pressed={done} onClick={() => toggle(slug)}>
      {done ? <CheckCircle2 aria-hidden /> : <Circle aria-hidden />}{done ? "Marked as read" : "Mark as read"}
    </Button>
  );
}
