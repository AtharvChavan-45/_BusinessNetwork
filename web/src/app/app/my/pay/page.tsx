"use client";

import { useState } from "react";
import { Async, DataTable, KeyValues, PageHeader, Section, StatusBadge, useFetch } from "@/components/kit";
import { BarsChart } from "@/components/charts";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { date, label, money, number, todayIST } from "@/lib/format";

type Earnings = { estimatedTotal: number; explanation: string; from: string; to: string; salaryType: string; daily: { date: string; amount: number; explanation: string }[] };
type Salary = { id: string; periodStart: string; periodEnd: string; salaryType: string; units: number; basicAmount: number; overtimeAmount: number; bonus: number; deduction: number; totalSalary: number; paymentStatus: string; components: { id: string; componentType: string; name: string; amount: number }[] };

export default function MyPayPage() {
  const [from, setFrom] = useState(todayIST().slice(0, 8) + "01");
  const [to, setTo] = useState(todayIST());
  const earn = useFetch<Earnings>(`/api/workers/me/earnings?from=${from}&to=${to}`);
  const sal = useFetch<Salary[]>("/api/salaries/me");
  return (
    <>
      <PageHeader title="Earnings & salary" description="Estimated earnings come from verified attendance and work. The final salary is calculated and approved by the accounts team." />
      <div className="space-y-6">
        <Section title="Estimated earnings" actions={
          <div className="flex items-end gap-2">
            <div className="space-y-1"><Label htmlFor="ef">From</Label><Input id="ef" type="date" value={from} onChange={(e) => setFrom(e.target.value)} /></div>
            <div className="space-y-1"><Label htmlFor="et">To</Label><Input id="et" type="date" value={to} onChange={(e) => setTo(e.target.value)} /></div>
          </div>
        }>
          <Async q={earn}>
            {(e) => (
              <div className="space-y-4">
                <KeyValues cols={3} items={[["Estimated total", money(e.estimatedTotal)], ["Pay model", label(e.salaryType)], ["How it is calculated", e.explanation]]} />
                {e.daily.length > 1 && <BarsChart data={e.daily as Record<string, unknown>[]} x="date" series={[{ key: "amount", label: "Earned", slot: 1 }]} />}
              </div>
            )}
          </Async>
        </Section>
        <Section title="Salary records">
          <Async q={sal}>
            {(rows) => (
              <DataTable searchable={false} rows={rows} empty="No salary records yet."
                columns={[
                  { key: "period", header: "Period", render: (s) => `${date(s.periodStart)} – ${date(s.periodEnd)}` },
                  { key: "units", header: "Units", align: "right", render: (s) => number(s.units) },
                  { key: "components", header: "Breakdown", render: (s) => <ul className="text-xs">{s.components.map((c) => <li key={c.id}>{c.componentType === "DEDUCTION" ? "−" : "+"} {c.name}: {money(c.amount)}</li>)}</ul> },
                  { key: "totalSalary", header: "Total", align: "right", render: (s) => <strong>{money(s.totalSalary)}</strong> },
                  { key: "paymentStatus", header: "Status", render: (s) => <StatusBadge value={s.paymentStatus} /> },
                ]} />
            )}
          </Async>
        </Section>
      </div>
    </>
  );
}
