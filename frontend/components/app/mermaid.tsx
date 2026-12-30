"use client";
import { useTheme } from "next-themes";
import { useEffect, useId, useState } from "react";

/** Renders a ```mermaid block as an SVG diagram. The library is only downloaded on pages that actually contain a diagram. */
let queue: Promise<unknown> = Promise.resolve();   // mermaid renders one diagram at a time; parallel renders can clobber each other's temp nodes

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
        mermaid.initialize({ startOnLoad: false, securityLevel: "strict", theme: resolvedTheme === "dark" ? "dark" : "neutral", fontFamily: "inherit" });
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
  const labelled = svg.replace(/<svg\b/, '<svg aria-label="Diagram"');   // axe: an svg exposed as a graphic needs a name
  return <div tabIndex={0} aria-label="Diagram, scrollable" role="group" className="my-4 overflow-x-auto rounded-xl border bg-white p-3 [&_svg]:mx-auto [&_svg]:h-auto [&_svg]:max-w-full dark:bg-slate-900" dangerouslySetInnerHTML={{ __html: labelled }} />;
}
