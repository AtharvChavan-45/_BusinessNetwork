"use client";

import Link from "next/link";
import { Async, DataTable, FormDialog, Notice, PageHeader, Section, StatusBadge, useFetch } from "@/components/kit";
import { api } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import { date, dateTime, money, number, pct, todayIST } from "@/lib/format";

type BatchRow = { id: string; status: string; record_date: string; total_distributable: number; total_proposed: number; tds_rate: number; approval_id?: string; created_at: string; period_name: string; proposed_by_name: string };
type Mine = { id: string; period_name: string; batch_status: string; record_date: string; shares_held: number; share_percentage: number; proposed_amount: number; tds_amount: number; net_amount: number; payment_status: string; payment_date?: string };
type Period = { id: string; periodName: string; distributableProfit: number; status: string };

export default function DistributionsPage() {
  const { hasRole } = useAuth();
  const list = useFetch<BatchRow[]>("/api/distributions");
  const mine = useFetch<Mine[]>(hasRole("SHAREHOLDER") ? "/api/distributions/mine" : null);
  const periods = useFetch<Period[]>("/api/closing/periods");
  const closed = (periods.data ?? []).filter((p) => p.status === "CLOSED");

  return (
    <>
      <PageHeader
        title="Profit distribution"
        description="Dividends follow a fixed workflow: propose → accountant verification (by a different accountant) → legal check with Board resolution → shareholder vote → declaration → payment. Shares are allocated pro-rata on the record date, with TDS where applicable."
        actions={
          hasRole("ACCOUNTANT", "ADMIN", "SUPER_ADMIN") && (
            <FormDialog title="Propose distribution" description="The amount cannot exceed the period's distributable profit or accumulated profits." trigger="Propose distribution"
              fields={[
                { name: "financialPeriodId", label: "Closed period", type: "select", required: true, raw: true, options: closed.map((p) => ({ value: p.id, label: `${p.periodName} · distributable ${money(p.distributableProfit)}` })) },
                { name: "amount", label: "Total amount (₹)", type: "number", required: true },
                { name: "recordDate", label: "Record date", type: "date", defaultValue: todayIST(), required: true, help: "Shareholders on the register at this date receive the dividend." },
              ]}
              onSubmit={(v) => api.post("/api/distributions", v)} onDone={list.reload} success="Distribution proposed" />
          )
        }
      />
      <div className="space-y-6">
        {mine.data && (
          <Section title="My dividends">
            <DataTable rows={mine.data} searchable={false} empty="No dividends yet."
              columns={[
                { key: "period_name", header: "Period" },
                { key: "record_date", header: "Record date", render: (r) => date(r.record_date) },
                { key: "shares_held", header: "Shares", align: "right", render: (r) => number(r.shares_held) },
                { key: "share_percentage", header: "Share", align: "right", render: (r) => pct(r.share_percentage) },
                { key: "proposed_amount", header: "Gross", align: "right", render: (r) => money(r.proposed_amount) },
                { key: "tds_amount", header: "TDS", align: "right", render: (r) => money(r.tds_amount) },
                { key: "net_amount", header: "Net", align: "right", render: (r) => money(r.net_amount) },
                { key: "payment_status", header: "Status", render: (r) => <StatusBadge value={r.payment_status} /> },
              ]} />
          </Section>
        )}
        <Section title="Distribution batches">
          {closed.every((p) => Number(p.distributableProfit) <= 0) && <div className="mb-4"><Notice>No closed period currently shows distributable profit, so a distribution cannot be proposed yet.</Notice></div>}
          <Async q={list}>
            {(rows) => (
              <DataTable rows={rows} searchable={false} empty="No distributions proposed yet."
                columns={[
                  { key: "period_name", header: "Period", render: (r) => <Link className="font-medium hover:underline" href={`/app/distributions/${r.id}`}>{r.period_name}</Link> },
                  { key: "record_date", header: "Record date", render: (r) => date(r.record_date) },
                  { key: "total_distributable", header: "Distributable", align: "right", render: (r) => money(r.total_distributable) },
                  { key: "total_proposed", header: "Proposed", align: "right", render: (r) => money(r.total_proposed) },
                  { key: "proposed_by_name", header: "Proposed by" },
                  { key: "created_at", header: "Created", render: (r) => dateTime(r.created_at) },
                  { key: "status", header: "Status", render: (r) => <StatusBadge value={r.status} /> },
                ]} />
            )}
          </Async>
        </Section>
      </div>
    </>
  );
}
