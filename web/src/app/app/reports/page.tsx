"use client";

import { useState } from "react";
import { Download } from "lucide-react";
import { ActionButton, Async, DataTable, PageHeader, Section, selectClass, useFetch } from "@/components/kit";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { download } from "@/lib/api";
import { dateTime, label, money, number, todayIST } from "@/lib/format";
import { useBusinessOptions } from "@/lib/lookups";

type Report = { title: string; columns: string[]; rows: Record<string, unknown>[] };

const MONEY_HINT = /(amount|revenue|expense|price|value|salary|paid|refunded|balance|debit|credit|profit|capital|cost|tds|net|gross|total)/i;

function cell(col: string, v: unknown) {
  if (v === null || v === undefined) return "—";
  if (typeof v === "number") return MONEY_HINT.test(col) ? money(v) : number(v);
  if (typeof v === "string" && /^\d{4}-\d{2}-\d{2}T/.test(v)) return dateTime(v);
  return String(v);
}

export default function ReportsPage() {
  const catalog = useFetch<Record<string, string>>("/api/reports");
  const biz = useBusinessOptions();
  const [key, setKey] = useState("monthly-trend");
  const [from, setFrom] = useState(todayIST().slice(0, 8) + "01");
  const [to, setTo] = useState(todayIST());
  const [businessId, setBusinessId] = useState("");
  const qs = new URLSearchParams({ from, to });
  if (businessId) qs.set("businessId", businessId);
  const rep = useFetch<Report>(key ? `/api/reports/${key}?${qs}` : null);

  return (
    <>
      <PageHeader title="Reports" description="Every report can be exported to CSV (opens in Excel) or PDF. Exports are recorded in the audit log." />
      <Section>
        <div className="flex flex-wrap items-end gap-3">
          <div className="space-y-1">
            <Label htmlFor="rk">Report</Label>
            <select id="rk" className={`${selectClass} w-64`} value={key} onChange={(e) => setKey(e.target.value)}>
              {Object.entries(catalog.data ?? {}).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
            </select>
          </div>
          <div className="space-y-1"><Label htmlFor="rf">From</Label><Input id="rf" type="date" value={from} onChange={(e) => setFrom(e.target.value)} /></div>
          <div className="space-y-1"><Label htmlFor="rt">To</Label><Input id="rt" type="date" value={to} onChange={(e) => setTo(e.target.value)} /></div>
          <div className="space-y-1">
            <Label htmlFor="rb">Business</Label>
            <select id="rb" className={`${selectClass} w-56`} value={businessId} onChange={(e) => setBusinessId(e.target.value)}>
              <option value="">All</option>
              {biz.map((b) => <option key={b.value} value={b.value}>{b.label}</option>)}
            </select>
          </div>
          <ActionButton size="default" run={() => download(`/api/reports/${key}/export?format=csv&${qs}`, `${key}.csv`)} success="CSV downloaded"><Download /> CSV</ActionButton>
          <ActionButton size="default" run={() => download(`/api/reports/${key}/export?format=pdf&${qs}`, `${key}.pdf`)} success="PDF downloaded"><Download /> PDF</ActionButton>
        </div>
      </Section>
      <div className="mt-6">
        <Async q={rep}>
          {(r) => (
            <Section title={r.title}>
              <DataTable
                rows={r.rows.map((x, i) => ({ ...x, id: String(i) }))}
                pageSize={25}
                columns={r.columns.map((c) => ({ key: c, header: label(c), align: r.rows.some((x) => typeof x[c] === "number") ? ("right" as const) : undefined, render: (x: Record<string, unknown>) => cell(c, x[c]) }))}
              />
            </Section>
          )}
        </Async>
      </div>
    </>
  );
}
