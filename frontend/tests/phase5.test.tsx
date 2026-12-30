import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { MiniMarkdown } from "@/components/app/mini-markdown";
import { LANGS, STATUS_LABEL } from "@/lib/practice";

describe("MiniMarkdown", () => {
  it("renders headings, lists, inline code and bold", () => {
    render(<MiniMarkdown text={"## Two Sum\n\nGiven `n` numbers find **one** pair.\n\n### Constraints\n* `2 <= n`\n* exactly one pair"} />);
    expect(screen.getByRole("heading", { name: "Two Sum" })).toBeInTheDocument();
    expect(screen.getByText("n", { selector: "code" })).toBeInTheDocument();
    expect(screen.getByText("one", { selector: "strong" })).toBeInTheDocument();
    expect(screen.getAllByRole("listitem")).toHaveLength(2);
  });
  it("never injects HTML from the text", () => {
    const { container } = render(<MiniMarkdown text={'<img src=x onerror="alert(1)"> <script>alert(2)</script>\n\n```\n<b>raw</b>\n```'} />);
    expect(container.querySelector("img")).toBeNull();
    expect(container.querySelector("script")).toBeNull();
    expect(container.querySelector("b")).toBeNull();
    expect(container.textContent).toContain("<script>alert(2)</script>");
    expect(container.querySelector("pre")?.textContent).toBe("<b>raw</b>");
  });
});

describe("practice constants", () => {
  it("offers exactly the languages the backend supports", () => {
    expect(LANGS.map((l) => l.id).sort()).toEqual(["cpp", "java", "javascript", "python"]);
  });
  it("labels every verdict the backend can return", () => {
    for (const k of ["ACCEPTED", "WRONG_ANSWER", "COMPILATION_ERROR", "RUNTIME_ERROR", "TIME_LIMIT_EXCEEDED", "MEMORY_LIMIT_EXCEEDED"]) expect(STATUS_LABEL[k]).toBeTruthy();
  });
});
