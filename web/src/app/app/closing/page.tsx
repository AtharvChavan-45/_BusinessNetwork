"use client";

import { useState } from "react";
import { Download } from "lucide-react";
import { ActionButton, Async, DataTable, KeyValues, Notice, PageHeader, Section, StatusBadge, useFetch } from "@/components/kit";
import { Dialog, DialogContent, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { api, download } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import { date, dateTime, label, money, pct } from "@/lib/format";

type Period = {
  id: string; periodName: string; startDate: string; endDate: string; totalRevenue: number; totalExpenses: number; salaryExpense: number; maintenanceExpense: number;
  depreciation: number; taxProvision: number; reserveAmount: number; netProfit: number; distributableProfit: number; status: string; closedAt?: string;
};
type Run = { id: string; financialPeriodId: string; runKey: string; status: string; triggeredBy: string; reportJson?: string; reportDocumentId?: string; startedAt: string; completedAt?: string; errorMessage?: string };

function previousMonth() {
  const d = new Date(new Date().toLocaleString("en-US", { timeZone: "Asia/Kolkata" }));
  d.setDate(1);
  d.setMonth(d.getMonth() - 1);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}`;
}

export default function ClosingPage() {
  const { hasRole } = useAuth();
  const periods = useFetch<Period[]>("/api/closing/periods");
  const runs = useFetch<Run[]>(hasRole("ACCOUNTANT", "ADMIN", "SUPER_ADMIN") ? "/api/closing/runs" : null);
  const [month, setMonth] = useState(previousMonth());
  const [open, setOpen] = useState<Run | null>(null);
  const report = open?.reportJson ? (JSON.parse(open.reportJson) as Record<string, unknown>) : null;

  return (
    <>
      <PageHeader
        title="Monthly closing"
        description="Runs automatically at 18:00 IST on the 1st of each month for the previous month. It posts depreciation and a tax provision, computes reserve and distributable profit, and stores a PDF report. Running it twice is safe: it is idempotent."
        actions={
          hasRole("ACCOUNTANT", "SUPER_ADMIN") && (
            <div className="flex items-center gap-2">
              <Input type="month" className="w-40" value={month} onChange={(e) => setMonth(e.target.value)} aria-label="Month to close" />
              <ActionButton variant="default" size="default" confirm={`Close ${month}? This posts depreciation and tax provision entries for that month. Only past months can be closed.`}
                run={() => api.post(`/api/closing/run?month=${month}`)} onDone={() => { periods.reload(); runs.reload(); }} success="Closing finished">
                Run closing
              </ActionButton>
            </div>
          )
        }
      />
      <Notice>Distributable profit is only an indicative figure. Closing never distributes money; a dividend needs accounting verification, a Board resolution and a shareholder vote (see Profit distribution).</Notice>
      <div className="mt-6 space-y-6">
        <Section title="Financial periods">
          <Async q={periods}>
            {(rows) => (
              <DataTable rows={rows} searchable={false}
                columns={[
                  { key: "periodName", header: "Period", render: (p) => <span className="font-medium">{p.periodName}</span> },
                  { key: "totalRevenue", header: "Revenue", align: "right", render: (p) => money(p.totalRevenue) },
                  { key: "totalExpenses", header: "Expenses", align: "right", render: (p) => money(p.totalExpenses) },
                  { key: "depreciation", header: "Depreciation", align: "right", render: (p) => money(p.depreciation) },
                  { key: "taxProvision", header: "Tax provision", align: "right", render: (p) => money(p.taxProvision) },
                  { key: "netProfit", header: "Net profit", align: "right", render: (p) => money(p.netProfit) },
                  { key: "reserveAmount", header: "Reserve", align: "right", render: (p) => money(p.reserveAmount) },
                  { key: "distributableProfit", header: "Distributable", align: "right", render: (p) => <strong>{money(p.distributableProfit)}</strong> },
                  { key: "status", header: "Status", render: (p) => <StatusBadge value={p.status} /> },
                  { key: "closedAt", header: "Closed", render: (p) => dateTime(p.closedAt) },
                ]} />
            )}
          </Async>
        </Section>
        {runs.data && (
          <Section title="Closing runs">
            <DataTable rows={runs.data} searchable={false} onRowClick={setOpen}
              columns={[
                { key: "runKey", header: "Month" },
                { key: "triggeredBy", header: "Trigger", render: (r) => label(r.triggeredBy) },
                { key: "startedAt", header: "Started", render: (r) => dateTime(r.startedAt) },
                { key: "completedAt", header: "Completed", render: (r) => dateTime(r.completedAt) },
                { key: "status", header: "Status", render: (r) => <StatusBadge value={r.status} /> },
              ]}
              actions={(r) => r.reportDocumentId ? <ActionButton run={() => download(`/api/documents/${r.reportDocumentId}/download`, `closing-${r.runKey}.pdf`)} success="Report downloaded"><Download /> PDF</ActionButton> : null} />
          </Section>
        )}
      </div>
      <Dialog open={!!open} onOpenChange={(o) => !o && setOpen(null)}>
        <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-2xl">
          <DialogHeader><DialogTitle>Closing report · {open?.runKey}</DialogTitle></DialogHeader>
          {report && (
            <>
              <KeyValues cols={3} items={Object.entries(report).filter(([, v]) => typeof v !== "object").map(([k, v]) => [label(k.replace(/([A-Z])/g, "_$1")), typeof v === "number" ? (k.toLowerCase().includes("percent") ? pct(v) : money(v)) : String(v)] as [string, string])} />
            </>
          )}
          {open?.errorMessage && <p className="text-sm text-destructive">{open.errorMessage}</p>}
          <p className="text-xs text-muted-foreground">Period {open && date(periods.data?.find((p) => p.id === open.financialPeriodId)?.startDate)} – {open && date(periods.data?.find((p) => p.id === open.financialPeriodId)?.endDate)}</p>
        </DialogContent>
      </Dialog>
    </>
  );
}
