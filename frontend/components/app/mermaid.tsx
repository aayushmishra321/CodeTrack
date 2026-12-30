"use client";
import * as Dialog from "@radix-ui/react-dialog";
import { Maximize2, X } from "lucide-react";
import { useTheme } from "next-themes";
import { useEffect, useId, useState } from "react";

/** Renders a ```mermaid block as an SVG diagram. The library is only downloaded on pages that actually contain a diagram. */
let queue: Promise<unknown> = Promise.resolve();   // mermaid renders one diagram at a time; parallel renders can clobber each other's temp nodes

/** Smallest scale a diagram is drawn at inside the page. Wider diagrams scroll sideways instead of shrinking until the text is unreadable. */
const MIN_SCALE = 0.75;

/** Gives the svg a name for screen readers and sets its width: fluid down to MIN_SCALE of its natural width (`natural` => exact natural size). */
function prepare(svg: string, mode: "inline" | "natural") {
  const w = Number(/viewBox="[-\d.]+ [-\d.]+ ([\d.]+) [\d.]+"/.exec(svg)?.[1] ?? 0);
  const out = svg.replace(/^<svg\b([^>]*)>/, (_m, attrs: string) => {
    const keep = /\sstyle="([^"]*)"/.exec(attrs)?.[1] ?? "";   // mermaid keeps its theme colours as CSS variables in the svg's own style: never drop it
    const rest = attrs.replace(/\s(style|width|height)="[^"]*"/g, "");
    const style = !w ? "max-width:100%" : mode === "natural" ? `width:${Math.round(w)}px;max-width:none` : `width:100%;min-width:${Math.round(w * MIN_SCALE)}px;max-width:${Math.round(w)}px`;
    return `<svg aria-label="Diagram"${rest} style="${keep.replace(/"/g, "'")};${style}">`;
  });
  return { html: out, shrunk: w > 0 && w * MIN_SCALE > 0 && w > 720 };
}

export function Mermaid({ chart }: { chart: string }) {
  const id = `mmd${useId().replace(/[^a-z0-9]/gi, "")}`;
  const { resolvedTheme } = useTheme();
  const [svg, setSvg] = useState<string | null>(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    let off = false;
    queue = queue.then(async () => {
      if (off) return;
      try {
        const mermaid = (await import("mermaid")).default;
        mermaid.initialize({ startOnLoad: false, securityLevel: "strict", theme: resolvedTheme === "dark" ? "dark" : "neutral",
          fontFamily: getComputedStyle(document.body).fontFamily });   // measure text in the font the page really shows, or labels overflow their boxes
        const out = await mermaid.render(id, chart.trim());
        if (!off) { setSvg(out.svg); setFailed(false); }
      } catch {
        document.getElementById(`d${id}`)?.remove();   // mermaid leaves its error banner in <body> when a diagram does not parse
        if (!off) setFailed(true);
      }
    });
    return () => { off = true; };
  }, [chart, id, resolvedTheme]);

  if (failed) return <pre tabIndex={0} className="my-4 overflow-x-auto rounded-xl border bg-[#0b1230] p-4 text-sm leading-6 text-slate-100"><code>{chart}</code></pre>;
  if (!svg) return <div role="img" aria-label="Diagram loading" className="my-4 h-32 animate-pulse rounded-xl border bg-muted" />;
  const inline = prepare(svg, "inline"), natural = prepare(svg, "natural");
  const surface = "bg-white dark:bg-slate-900";
  return (
    <div className="group relative my-4">
      <div tabIndex={0} role="group" aria-label="Diagram, scrollable" className={`overflow-x-auto rounded-xl border p-3 [&_svg]:mx-auto [&_svg]:h-auto ${surface}`} dangerouslySetInnerHTML={{ __html: inline.html }} />
      <Dialog.Root>
        <Dialog.Trigger className="absolute right-2 top-2 inline-flex items-center gap-1.5 rounded-lg border bg-card px-2.5 py-1.5 text-xs font-medium shadow-sm hover:bg-muted focus-visible:outline-2 focus-visible:outline-offset-2">
          <Maximize2 className="size-3.5" aria-hidden />Expand<span className="sr-only"> diagram</span>
        </Dialog.Trigger>
        <Dialog.Portal>
          <Dialog.Overlay className="fixed inset-0 z-50 bg-black/60" />
          <Dialog.Content aria-describedby={undefined} className={`fixed inset-3 z-50 flex flex-col overflow-hidden rounded-2xl border shadow-2xl sm:inset-6 ${surface}`}>
            <div className="flex items-center justify-between border-b px-4 py-2">
              <Dialog.Title className="text-sm font-semibold">Diagram (actual size, scroll to pan)</Dialog.Title>
              <Dialog.Close className="grid size-8 place-items-center rounded-lg hover:bg-muted" aria-label="Close"><X className="size-4" aria-hidden /></Dialog.Close>
            </div>
            <div tabIndex={0} className="flex-1 overflow-auto p-4" dangerouslySetInnerHTML={{ __html: natural.html }} />
          </Dialog.Content>
        </Dialog.Portal>
      </Dialog.Root>
    </div>
  );
}
