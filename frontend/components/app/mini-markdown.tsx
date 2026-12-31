import { Fragment } from "react";

/** Renders the small Markdown subset used by native problem statements (headings, paragraphs, bullets, numbered lists, `code`, **bold**, fenced blocks) as React nodes. Never injects HTML. */
function inline(text: string) {
  return text.split(/(`[^`]+`|\*\*[^*]+\*\*)/g).map((p, i) => {
    if (p.startsWith("`") && p.endsWith("`") && p.length > 2) return <code key={i} className="rounded bg-muted px-1 py-0.5 font-mono text-[0.85em]">{p.slice(1, -1)}</code>;
    if (p.startsWith("**") && p.endsWith("**") && p.length > 4) return <strong key={i}>{p.slice(2, -2)}</strong>;
    return <Fragment key={i}>{p}</Fragment>;
  });
}

export function MiniMarkdown({ text }: { text: string }) {
  const out: React.ReactNode[] = [];
  const lines = text.replace(/\r\n/g, "\n").split("\n");
  let i = 0, k = 0;
  while (i < lines.length) {
    const l = lines[i];
    if (l.startsWith("```")) {
      const buf: string[] = []; i++;
      while (i < lines.length && !lines[i].startsWith("```")) buf.push(lines[i++]);
      i++; out.push(<pre key={k++} className="overflow-x-auto rounded-md bg-muted p-3 font-mono text-xs">{buf.join("\n")}</pre>); continue;
    }
    const h = /^(#{1,4})\s+(.*)$/.exec(l);
    if (h) { const lvl = h[1].length; out.push(lvl <= 2 ? <h2 key={k++} className="mt-1 text-lg font-semibold tracking-tight">{inline(h[2])}</h2> : <h3 key={k++} className="mt-3 text-sm font-semibold uppercase tracking-wide text-muted-foreground">{inline(h[2])}</h3>); i++; continue; }
    if (/^\s*[*-]\s+/.test(l)) {
      const items: string[] = [];
      while (i < lines.length && /^\s*[*-]\s+/.test(lines[i])) items.push(lines[i++].replace(/^\s*[*-]\s+/, ""));
      out.push(<ul key={k++} className="list-disc space-y-1 pl-5">{items.map((t, j) => <li key={j}>{inline(t)}</li>)}</ul>); continue;
    }
    if (/^\s*\d+[.)]\s+/.test(l)) {
      const items: string[] = [];
      while (i < lines.length && /^\s*\d+[.)]\s+/.test(lines[i])) items.push(lines[i++].replace(/^\s*\d+[.)]\s+/, ""));
      out.push(<ol key={k++} className="list-decimal space-y-1 pl-5">{items.map((t, j) => <li key={j}>{inline(t)}</li>)}</ol>); continue;
    }
    if (l.trim() === "") { i++; continue; }
    const para: string[] = [];
    while (i < lines.length && lines[i].trim() !== "" && !lines[i].startsWith("#") && !lines[i].startsWith("```") && !/^\s*[*-]\s+/.test(lines[i]) && !/^\s*\d+[.)]\s+/.test(lines[i])) para.push(lines[i++]);
    out.push(<p key={k++}>{inline(para.join(" "))}</p>);
  }
  return <div className="space-y-3 text-sm leading-relaxed">{out}</div>;
}
