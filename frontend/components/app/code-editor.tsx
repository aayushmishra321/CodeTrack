"use client";
import { useTheme } from "next-themes";
import { useEffect, useRef } from "react";
import type * as Monaco from "monaco-editor";

/**
 * Monaco, bundled locally (no CDN, works offline and under a strict CSP). Only the four supported languages and the generic editor worker are
 * loaded, so no TypeScript language service is pulled in. Load this module with next/dynamic and ssr:false.
 */
type Props = { value: string; language: string; onChange: (v: string) => void; onRun?: () => void; onSubmit?: () => void; label: string };
let monacoPromise: Promise<typeof Monaco> | null = null;
function loadMonaco() {
  monacoPromise ??= (async () => {
    (self as unknown as { MonacoEnvironment: unknown }).MonacoEnvironment = { getWorker: () => new Worker(new URL("monaco-editor/esm/vs/editor/editor.worker.js", import.meta.url)) };
    const m = await import("monaco-editor/esm/vs/editor/editor.api");
    await Promise.all([import("monaco-editor/esm/vs/editor/editor.all"), import("monaco-editor/esm/vs/basic-languages/python/python.contribution"),
      import("monaco-editor/esm/vs/basic-languages/java/java.contribution"), import("monaco-editor/esm/vs/basic-languages/cpp/cpp.contribution"),
      import("monaco-editor/esm/vs/basic-languages/javascript/javascript.contribution")]);
    return m as typeof Monaco;
  })();
  return monacoPromise;
}

export default function CodeEditor({ value, language, onChange, onRun, onSubmit, label }: Props) {
  const host = useRef<HTMLDivElement>(null);
  const editor = useRef<Monaco.editor.IStandaloneCodeEditor | null>(null);
  const model = useRef<Monaco.editor.ITextModel | null>(null);
  const cb = useRef({ onChange, onRun, onSubmit });
  useEffect(() => { cb.current = { onChange, onRun, onSubmit }; });
  const { resolvedTheme } = useTheme();

  useEffect(() => {
    let disposed = false; let sub: Monaco.IDisposable | undefined;
    loadMonaco().then((m) => {
      if (disposed || !host.current) return;
      model.current = m.editor.createModel(value, language);
      editor.current = m.editor.create(host.current, {
        model: model.current, theme: resolvedTheme === "dark" ? "vs-dark" : "vs", automaticLayout: true, minimap: { enabled: false }, fontSize: 14, tabSize: 4,
        scrollBeyondLastLine: false, ariaLabel: label, fontFamily: "var(--font-mono), ui-monospace, Menlo, Consolas, monospace", padding: { top: 8 }, renderLineHighlight: "line",
      });
      sub = editor.current.onDidChangeModelContent(() => cb.current.onChange(editor.current!.getValue()));
      editor.current.addCommand(m.KeyMod.CtrlCmd | m.KeyCode.Enter, () => cb.current.onRun?.());
      editor.current.addCommand(m.KeyMod.CtrlCmd | m.KeyMod.Shift | m.KeyCode.Enter, () => cb.current.onSubmit?.());
    });
    return () => { disposed = true; sub?.dispose(); editor.current?.dispose(); model.current?.dispose(); editor.current = null; model.current = null; };
    // eslint-disable-next-line react-hooks/exhaustive-deps -- the editor is created once; value/language/theme are synced below
  }, []);

  useEffect(() => { const e = editor.current; if (e && e.getValue() !== value) e.setValue(value); }, [value]);
  useEffect(() => { loadMonaco().then((m) => { if (model.current) m.editor.setModelLanguage(model.current, language); }); }, [language]);
  useEffect(() => { loadMonaco().then((m) => m.editor.setTheme(resolvedTheme === "dark" ? "vs-dark" : "vs")); }, [resolvedTheme]);

  return <div ref={host} className="h-full min-h-[320px] w-full overflow-hidden rounded-md border" role="group" aria-label={label} />;
}
