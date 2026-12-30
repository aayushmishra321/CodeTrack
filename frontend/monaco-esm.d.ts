// Deep ESM entry points of monaco-editor have no bundled typings; the editor API shape is the package's main typings.
declare module "monaco-editor/esm/vs/editor/editor.api" { export * from "monaco-editor"; }
declare module "monaco-editor/esm/vs/editor/editor.all";
declare module "monaco-editor/esm/vs/basic-languages/python/python.contribution";
declare module "monaco-editor/esm/vs/basic-languages/java/java.contribution";
declare module "monaco-editor/esm/vs/basic-languages/cpp/cpp.contribution";
declare module "monaco-editor/esm/vs/basic-languages/javascript/javascript.contribution";
