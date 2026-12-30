import "katex/dist/katex.min.css";
import Link from "next/link";
import { isValidElement } from "react";
import type { Components } from "react-markdown";
import Markdown from "react-markdown";
import rehypeKatex from "rehype-katex";
import rehypeRaw from "rehype-raw";
import rehypeSlug from "rehype-slug";
import remarkGfm from "remark-gfm";
import remarkMath from "remark-math";
import { Mermaid } from "@/components/app/mermaid";
import { cn } from "@/lib/utils";

/** The sync script has already turned every image reference into an absolute /notes/... path or an https URL. */
const components: Components = {
    h1: ({ children }) => <h1 className="mb-4 text-3xl font-semibold tracking-tight">{children}</h1>,
    h2: ({ children, id }) => <h2 id={id} className="mb-3 mt-10 scroll-mt-24 border-b pb-2 text-xl font-semibold tracking-tight">{children}</h2>,
    h3: ({ children, id }) => <h3 id={id} className="mb-2 mt-7 scroll-mt-24 text-lg font-semibold">{children}</h3>,
    h4: ({ children, id }) => <h4 id={id} className="mb-1.5 mt-5 scroll-mt-24 font-semibold">{children}</h4>,
    p: ({ children }) => <p className="my-3 leading-7">{children}</p>,
    ul: ({ children }) => <ul className="my-3 list-disc space-y-1.5 pl-6 leading-7 marker:text-accent">{children}</ul>,
    ol: ({ children }) => <ol className="my-3 list-decimal space-y-1.5 pl-6 leading-7 marker:text-accent">{children}</ol>,
    li: ({ children }) => <li className="pl-1">{children}</li>,
    a: ({ href, children }) => href?.startsWith("/")
      ? <Link href={href} className="font-medium text-accent underline underline-offset-4">{children}</Link>
      : <a href={href} target={href?.startsWith("http") ? "_blank" : undefined} rel="noopener noreferrer" className="font-medium text-accent underline underline-offset-4">{children}</a>,
    strong: ({ children }) => <strong className="font-semibold">{children}</strong>,
    blockquote: ({ children }) => <blockquote className="my-4 rounded-r-xl border-l-4 border-accent bg-accent-soft px-4 py-1 text-foreground/90">{children}</blockquote>,
    hr: () => <hr className="my-8" />,
    code: ({ className, children }) => (className === "language-mermaid"
      ? <Mermaid chart={String(children)} />
      : className?.startsWith("language-")
        ? <code className={cn("font-mono text-[0.85rem]", className)}>{children}</code>
        : <code className="rounded-md bg-slate-100 px-1.5 py-0.5 font-mono text-[0.85em] text-slate-900 dark:bg-slate-800 dark:text-slate-100">{children}</code>),
    pre: ({ children }) => isValidElement<{ className?: string }>(children) && children.props.className === "language-mermaid" ? <>{children}</> : <pre tabIndex={0} className="my-4 overflow-x-auto rounded-xl border bg-[#0b1230] p-4 text-sm leading-6 text-slate-100 shadow-inner">{children}</pre>,
    table: ({ children }) => <div tabIndex={0} className="my-5 overflow-x-auto rounded-xl border"><table className="w-full border-collapse text-sm">{children}</table></div>,
    thead: ({ children }) => <thead className="bg-muted text-left">{children}</thead>,
    th: ({ children }) => <th className="px-3 py-2 font-semibold">{children}</th>,
    td: ({ children }) => <td className="border-t px-3 py-2 align-top">{children}</td>,
    // Diagrams are mostly transparent PNGs: give them a light card so they stay legible in dark mode. Width attributes from the notes are only a hint.
    img: ({ src, alt, width }) => {
      const url = typeof src === "string" ? src : undefined;
      const img = (
        // eslint-disable-next-line @next/next/no-img-element -- static diagrams; sizes come from the notes themselves
        <img src={url} alt={alt ?? ""} loading="lazy" decoding="async" style={{ maxWidth: "100%", width: width ? Number(width) || undefined : undefined }} className="my-3 h-auto rounded-xl border bg-white p-2 shadow-sm" />
      );
      // Click a diagram to open it at full size in a new tab (class diagrams are wider than the reading column).
      return url ? <a href={url} target="_blank" rel="noopener noreferrer" title="Open full size" aria-label={`${alt || "Image"} (opens full size)`} className="inline-block max-w-full">{img}</a> : img;
    },
    div: ({ children }) => <div className="my-2 overflow-x-auto">{children}</div>,
};

/**
 * Renders a note's Markdown. The notes are content committed to this repo (raw HTML such as <img> and <div> is allowed).
 * ```mermaid fences become diagrams; `math` turns on LaTeX ($...$) for the few notes that use it.
 */
export function MarkdownDoc({ source, math, className }: { source: string; math?: boolean; className?: string }) {
  return (
    <div className={cn("min-w-0 text-[0.95rem]", className)}>
      <Markdown remarkPlugins={math ? [remarkGfm, remarkMath] : [remarkGfm]} rehypePlugins={math ? [rehypeRaw, rehypeSlug, rehypeKatex] : [rehypeRaw, rehypeSlug]} components={components}>{source}</Markdown>
    </div>
  );
}
