"use client";
import { Suspense } from "react";
import { ProblemExplorer } from "@/components/app/problem-explorer";
import { PageHeader } from "@/components/ui/misc";
import { useDatasetInfo } from "@/lib/hooks";
import { usePageTitle } from "@/lib/use-title";

export default function ProblemBankPage() {
  usePageTitle("Problem Bank");
  const info = useDatasetInfo();
  return (
    <>
      <PageHeader title="Problem Bank" description={info.data ? `${info.data.uniqueProblems.toLocaleString()} unique problems from ${info.data.companies} companies. Each links to its original page.` : "All unique problems from the imported company lists."} />
      <Suspense><ProblemExplorer showCompanies showPeriod /></Suspense>
    </>
  );
}
