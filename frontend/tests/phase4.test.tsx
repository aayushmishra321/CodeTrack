import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { NoteEditor } from "@/components/app/note-editor";
import { ProblemLine } from "@/components/app/problem-line";
import { WeeklyTrend } from "@/components/app/charts";

const mutate = vi.fn();
vi.mock("@/lib/auth", () => ({ useAuth: () => ({ state: "authed", user: { id: 1 } }) }));
vi.mock("@/lib/study", () => ({ useSaveNote: () => ({ mutate, isPending: false }) }));
vi.mock("@/lib/hooks", () => ({ useSetStatus: () => ({ mutate: vi.fn(), isPending: false }) }));
vi.mock("next/link", () => ({ default: ({ href, children, ...p }: { href: string; children: React.ReactNode }) => <a href={href} {...p}>{children}</a> }));
vi.mock("recharts", async () => { const a = await vi.importActual<typeof import("recharts")>("recharts"); return { ...a, ResponsiveContainer: ({ children }: { children: React.ReactNode }) => <div>{children}</div> }; });

const wrap = (ui: React.ReactNode) => render(<QueryClientProvider client={new QueryClient()}>{ui}</QueryClientProvider>);

describe("ProblemLine", () => {
  it("links to our problem page only (no guessed external URL) and shows difficulty as text", () => {
    wrap(<ul><ProblemLine slug="two-sum" title="Two Sum" difficulty="EASY" status="SOLVED"><span>extra</span></ProblemLine></ul>);
    expect(screen.getByRole("link", { name: "Two Sum" })).toHaveAttribute("href", "/problems/two-sum");
    expect(screen.getByText("Easy")).toBeInTheDocument();
    expect(screen.getByText("extra")).toBeInTheDocument();
    expect(document.querySelector('a[href^="http"]')).toBeNull();
  });
});

describe("NoteEditor", () => {
  it("sends the typed note with the problem it was opened from", async () => {
    mutate.mockClear();
    wrap(<NoteEditor problemSlug="two-sum" onDone={() => {}} />);
    await userEvent.type(screen.getByLabelText("Title"), "My trick");
    await userEvent.selectOptions(screen.getByLabelText("Type"), "MISTAKE");
    await userEvent.type(screen.getByLabelText("Text"), "off by one");
    await userEvent.click(screen.getByRole("button", { name: "Save note" }));
    expect(mutate).toHaveBeenCalledTimes(1);
    expect(mutate.mock.calls[0][0]).toMatchObject({ id: undefined, body: { kind: "MISTAKE", title: "My trick", bodyMd: "off by one", problemSlug: "two-sum" } });
  });
  it("requires a title and hides the problem field when tied to a problem", () => {
    wrap(<NoteEditor problemSlug="two-sum" onDone={() => {}} />);
    expect(screen.getByLabelText("Title")).toBeRequired();
    expect(screen.queryByLabelText("Problem")).toBeNull();
  });
  it("lets you pick a problem when opened from the Notes page", () => {
    wrap(<NoteEditor onDone={() => {}} />);
    expect(screen.getByLabelText("Problem")).toBeInTheDocument();
  });
});

describe("WeeklyTrend", () => {
  it("describes every week for screen readers, including zeros", () => {
    render(<WeeklyTrend weeks={[{ weekStart: "2026-12-14", solved: 0 }, { weekStart: "2026-12-21", solved: 3 }]} />);
    const img = screen.getByRole("img");
    expect(img.getAttribute("aria-label")).toContain("week of 2026-12-14: 0");
    expect(img.getAttribute("aria-label")).toContain("week of 2026-12-21: 3");
  });
});
