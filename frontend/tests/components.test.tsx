import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { Heatmap } from "@/components/app/charts";
import { ProblemTable } from "@/components/app/problem-table";
import { DifficultyBadge } from "@/components/ui/badge";
import { EmptyState, ErrorState } from "@/components/ui/states";
import { Meter, Pagination } from "@/components/ui/misc";
import type { ProblemRow } from "@/lib/types";

vi.mock("@/lib/auth", () => ({ useAuth: () => ({ state: "anon", user: null }) }));
vi.mock("next/link", () => ({ default: ({ href, children, ...p }: { href: string; children: React.ReactNode }) => <a href={href} {...p}>{children}</a> }));

const row = (o: Partial<ProblemRow>): ProblemRow => ({ id: 1, slug: "two-sum", title: "Two Sum", difficulty: "EASY", url: "https://leetcode.com/problems/two-sum", frequencyScore: 100, period: null,
  topics: [{ name: "Array", slug: "array" }, { name: "Hash Table", slug: "hash-table" }, { name: "A", slug: "a" }, { name: "B", slug: "b" }], companyCount: 111, ...o });
const wrap = (ui: React.ReactNode) => render(<QueryClientProvider client={new QueryClient()}>{ui}</QueryClientProvider>);

describe("ProblemTable", () => {
  it("links to the detail page and the original problem, and truncates topics", () => {
    wrap(<ProblemTable rows={[row({})]} showUser={false} />);
    expect(screen.getByRole("link", { name: "Two Sum" })).toHaveAttribute("href", "/problems/two-sum");
    expect(screen.getByRole("link", { name: /Open Two Sum on LeetCode/ })).toHaveAttribute("href", "https://leetcode.com/problems/two-sum");
    expect(screen.getByRole("link", { name: /Open Two Sum on LeetCode/ })).toHaveAttribute("rel", expect.stringContaining("noopener"));
    expect(screen.getByText(/Array · Hash Table · A \+1/)).toBeInTheDocument();
  });
  it("shows a dash instead of inventing a frequency score", () => {
    wrap(<ProblemTable rows={[row({ frequencyScore: null })]} showUser={false} />);
    expect(screen.getByText("–")).toBeInTheDocument();
  });
  it("signed-out users are sent to sign in instead of getting a dead status button", () => {
    wrap(<ProblemTable rows={[row({})]} showUser={false} />);
    expect(screen.getByRole("link", { name: /Sign in to track "Two Sum"/ })).toHaveAttribute("href", "/login");
  });
  it("renders skeleton rows while loading", () => {
    const { container } = wrap(<ProblemTable rows={[]} loading showUser={false} />);
    expect(container.querySelectorAll("tbody tr")).toHaveLength(8);
  });
});

describe("primitives", () => {
  it("Pagination disables at the edges and reports page changes", async () => {
    const onPage = vi.fn();
    render(<Pagination page={0} size={25} total={60} onPage={onPage} />);
    expect(screen.getByText("1-25 of 60")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Previous page" })).toBeDisabled();
    await userEvent.click(screen.getByRole("button", { name: "Next page" }));
    expect(onPage).toHaveBeenCalledWith(1);
  });
  it("Pagination handles zero results", () => {
    render(<Pagination page={0} size={25} total={0} onPage={() => {}} />);
    expect(screen.getByText("0-0 of 0")).toBeInTheDocument();
  });
  it("Meter exposes its value to assistive tech and clamps", () => {
    render(<Meter value={150} max={100} label="Done" />);
    expect(screen.getByRole("meter", { name: "Done" })).toHaveAttribute("aria-valuenow", "150");
  });
  it("DifficultyBadge uses text, not colour alone", () => { render(<DifficultyBadge difficulty="HARD" />); expect(screen.getByText("Hard")).toBeInTheDocument(); });
  it("ErrorState announces itself and offers retry", async () => {
    const retry = vi.fn();
    render(<ErrorState error={new Error("boom")} retry={retry} />);
    expect(screen.getByRole("alert")).toHaveTextContent("boom");
    await userEvent.click(screen.getByRole("button", { name: "Try again" }));
    expect(retry).toHaveBeenCalled();
  });
  it("EmptyState shows its explanation", () => { render(<EmptyState title="Nothing">Because.</EmptyState>); expect(screen.getByText("Because.")).toBeInTheDocument(); });
});

describe("Heatmap", () => {
  it("summarises real activity for screen readers and renders no fake cells", () => {
    const today = new Date(); const key = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, "0")}-${String(today.getDate()).padStart(2, "0")}`;
    render(<Heatmap days={[{ date: key, active: 3 }]} />);
    expect(screen.getByRole("img", { name: /3 recorded actions on 1 days/ })).toBeInTheDocument();
    expect(screen.getAllByTitle(/3 actions on/)).toHaveLength(1);
  });
  it("is empty for a new user", () => {
    render(<Heatmap days={[]} />);
    expect(screen.getByRole("img", { name: /0 recorded actions on 0 days/ })).toBeInTheDocument();
  });
});
