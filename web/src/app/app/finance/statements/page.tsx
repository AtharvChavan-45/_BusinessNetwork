"use client";

import { useState } from "react";
import { Download } from "lucide-react";
import { ActionButton, Async, DataTable, KeyValues, PageHeader, Section, StatusBadge, selectClass, useFetch } from "@/components/kit";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { download } from "@/lib/api";
import { date, label, money, todayIST } from "@/lib/format";

type Bal = { code: string; name: string; type: string; normalBalance?: string; debit: number; credit: number; balance: number };

function Export({ report, from, to, asOf }: { report: string; from?: string; to?: string; asOf?: string }) {
  const qs = new URLSearchParams();
  if (from) qs.set("from", from);
  if (to) qs.set("to", to);
  if (asOf) qs.set("to", asOf);
  return (
    <>
      <ActionButton size="sm" run={() => download(`/api/reports/${report}/export?format=pdf&${qs}`, `${report}.pdf`)} success="PDF downloaded"><Download /> PDF</ActionButton>
      <ActionButton size="sm" run={() => download(`/api/reports/${report}/export?format=csv&${qs}`, `${report}.csv`)} success="CSV downloaded"><Download /> CSV</ActionButton>
    </>
  );
}

function BalanceTable({ rows, total }: { rows: Bal[]; total?: [string, number] }) {
  return (
    <DataTable
      searchable={false}
      pageSize={100}
      rows={[...rows.map((r) => ({ ...r, id: r.code })), ...(total ? [{ id: "t", code: "", name: total[0], type: "", debit: 0, credit: 0, balance: total[1] }] : [])]}
      columns={[
        { key: "code", header: "Code" },
        { key: "name", header: "Account", render: (r) => (r.code ? r.name : <strong>{r.name}</strong>) },
        { key: "balance", header: "Amount", align: "right", render: (r) => (r.code ? money(r.balance) : <strong>{money(r.balance)}</strong>) },
      ]}
    />
  );
}

export default function StatementsPage() {
  const today = todayIST();
  const [from, setFrom] = useState(today.slice(0, 8) + "01");
  const [to, setTo] = useState(today);
  const [asOf, setAsOf] = useState(today);
  const [account, setAccount] = useState("1000");

  const tb = useFetch<{ rows: { code: string; name: string; type: string; debit: number; credit: number }[]; totalDebit: number; totalCredit: number; balanced: boolean; asOf: string }>(`/api/finance/reports/trial-balance?asOf=${asOf}`);
  const is = useFetch<{ revenue: Bal[]; expenses: Bal[]; totalRevenue: number; totalExpenses: number; netProfit: number }>(`/api/finance/reports/income-statement?from=${from}&to=${to}`);
  const bs = useFetch<{ assets: Bal[]; liabilities: Bal[]; equity: Bal[]; totalAssets: number; totalLiabilities: number; totalEquity: number; currentEarnings: number; totalLiabilitiesAndEquity: number; balanced: boolean }>(`/api/finance/reports/balance-sheet?asOf=${asOf}`);
  const cf = useFetch<{ operating: number; investing: number; financing: number; netChange: number; lines: { section: string; type: string; direction: string; amount: number }[] }>(`/api/finance/reports/cash-flow?from=${from}&to=${to}`);
  const coa = useFetch<Bal[]>(`/api/finance/chart-of-accounts?asOf=${asOf}`);
  const gl = useFetch<{ entryDate: string; entryNumber: string; description: string; business?: string; debit: number; credit: number; balance: number }[]>(`/api/finance/reports/general-ledger?accountCode=${account}&from=${from}&to=${to}`);

  return (
    <>
      <PageHeader title="Financial statements" description="Generated live from the double-entry ledger. Amounts in INR." />
      <Section>
        <div className="flex flex-wrap items-end gap-3">
          <div className="space-y-1"><Label htmlFor="pf">Period from</Label><Input id="pf" type="date" value={from} onChange={(e) => setFrom(e.target.value)} /></div>
          <div className="space-y-1"><Label htmlFor="pt">Period to</Label><Input id="pt" type="date" value={to} onChange={(e) => setTo(e.target.value)} /></div>
          <div className="space-y-1"><Label htmlFor="ao">As of (balances)</Label><Input id="ao" type="date" value={asOf} onChange={(e) => setAsOf(e.target.value)} /></div>
        </div>
      </Section>
      <Tabs defaultValue="is" className="mt-4">
        <TabsList className="flex-wrap">
          <TabsTrigger value="is">Income statement</TabsTrigger>
          <TabsTrigger value="bs">Balance sheet</TabsTrigger>
          <TabsTrigger value="tb">Trial balance</TabsTrigger>
          <TabsTrigger value="cf">Cash flow</TabsTrigger>
          <TabsTrigger value="gl">General ledger</TabsTrigger>
          <TabsTrigger value="coa">Chart of accounts</TabsTrigger>
        </TabsList>
        <TabsContent value="is">
          <Section title={`Income statement · ${date(from)} – ${date(to)}`} actions={<Export report="income-statement" from={from} to={to} />}>
            <Async q={is}>
              {(d) => (
                <div className="grid gap-6 lg:grid-cols-2">
                  <div><h3 className="mb-2 font-medium">Revenue</h3><BalanceTable rows={d.revenue} total={["Total revenue", d.totalRevenue]} /></div>
                  <div><h3 className="mb-2 font-medium">Expenses</h3><BalanceTable rows={d.expenses} total={["Total expenses", d.totalExpenses]} /></div>
                  <div className="text-lg font-semibold lg:col-span-2">Net profit: <span className={d.netProfit >= 0 ? "text-emerald-600" : "text-red-600"}>{money(d.netProfit)}</span></div>
                </div>
              )}
            </Async>
          </Section>
        </TabsContent>
        <TabsContent value="bs">
          <Section title={`Balance sheet · as of ${date(asOf)}`} actions={<Export report="balance-sheet" asOf={asOf} />}>
            <Async q={bs}>
              {(d) => (
                <div className="space-y-4">
                  <StatusBadge value={d.balanced ? "BALANCED" : "MISMATCH"} />
                  <div className="grid gap-6 lg:grid-cols-2">
                    <div><h3 className="mb-2 font-medium">Assets</h3><BalanceTable rows={d.assets} total={["Total assets", d.totalAssets]} /></div>
                    <div className="space-y-4">
                      <div><h3 className="mb-2 font-medium">Liabilities</h3><BalanceTable rows={d.liabilities} total={["Total liabilities", d.totalLiabilities]} /></div>
                      <div><h3 className="mb-2 font-medium">Equity</h3><BalanceTable rows={[...d.equity, { code: "—", name: "Current period earnings", type: "EQUITY", debit: 0, credit: 0, balance: d.currentEarnings }]} total={["Total liabilities & equity", d.totalLiabilitiesAndEquity]} /></div>
                    </div>
                  </div>
                </div>
              )}
            </Async>
          </Section>
        </TabsContent>
        <TabsContent value="tb">
          <Section title={`Trial balance · as of ${date(asOf)}`} actions={<Export report="trial-balance" asOf={asOf} />}>
            <Async q={tb}>
              {(d) => (
                <div className="space-y-3">
                  <StatusBadge value={d.balanced ? "BALANCED" : "MISMATCH"} />
                  <DataTable searchable={false} pageSize={100}
                    rows={[...d.rows.map((r) => ({ ...r, id: r.code })), { id: "t", code: "", name: "Totals", type: "", debit: d.totalDebit, credit: d.totalCredit }]}
                    columns={[
                      { key: "code", header: "Code" },
                      { key: "name", header: "Account", render: (r) => (r.code ? r.name : <strong>Totals</strong>) },
                      { key: "type", header: "Type", render: (r) => label(r.type) },
                      { key: "debit", header: "Debit", align: "right", render: (r) => (Number(r.debit) ? money(r.debit) : "") },
                      { key: "credit", header: "Credit", align: "right", render: (r) => (Number(r.credit) ? money(r.credit) : "") },
                    ]} />
                </div>
              )}
            </Async>
          </Section>
        </TabsContent>
        <TabsContent value="cf">
          <Section title={`Cash flow · ${date(from)} – ${date(to)}`} actions={<Export report="cash-flow" from={from} to={to} />}>
            <Async q={cf}>
              {(d) => (
                <div className="space-y-4">
                  <KeyValues cols={3} items={[["Operating", money(d.operating)], ["Investing", money(d.investing)], ["Financing", money(d.financing)], ["Net change in cash", money(d.netChange)]]} />
                  <DataTable searchable={false} rows={d.lines.map((l, i) => ({ ...l, id: String(i) }))}
                    columns={[
                      { key: "section", header: "Section", render: (l) => label(l.section) },
                      { key: "type", header: "Type", render: (l) => label(l.type) },
                      { key: "amount", header: "Amount", align: "right", render: (l) => money(l.amount) },
                    ]} />
                </div>
              )}
            </Async>
          </Section>
        </TabsContent>
        <TabsContent value="gl">
          <Section title="General ledger" actions={
            <select className={`${selectClass} w-72`} value={account} onChange={(e) => setAccount(e.target.value)} aria-label="Account">
              {(coa.data ?? []).map((a) => <option key={a.code} value={a.code}>{a.code} · {a.name}</option>)}
            </select>
          }>
            <Async q={gl}>
              {(rows) => (
                <DataTable searchable={false} rows={rows.map((r, i) => ({ ...r, id: String(i) }))}
                  columns={[
                    { key: "entryDate", header: "Date", render: (r) => date(r.entryDate) },
                    { key: "entryNumber", header: "Entry" },
                    { key: "description", header: "Description" },
                    { key: "business", header: "Business", render: (r) => r.business ?? "" },
                    { key: "debit", header: "Debit", align: "right", render: (r) => (Number(r.debit) ? money(r.debit) : "") },
                    { key: "credit", header: "Credit", align: "right", render: (r) => (Number(r.credit) ? money(r.credit) : "") },
                    { key: "balance", header: "Balance", align: "right", render: (r) => money(r.balance) },
                  ]} />
              )}
            </Async>
          </Section>
        </TabsContent>
        <TabsContent value="coa">
          <Section title="Chart of accounts">
            <Async q={coa}>
              {(rows) => (
                <DataTable rows={rows.map((r) => ({ ...r, id: r.code }))} pageSize={100}
                  columns={[
                    { key: "code", header: "Code" },
                    { key: "name", header: "Account" },
                    { key: "type", header: "Type", render: (r) => label(r.type) },
                    { key: "normalBalance", header: "Normal", render: (r) => label(r.normalBalance) },
                    { key: "debit", header: "Debits", align: "right", render: (r) => money(r.debit) },
                    { key: "credit", header: "Credits", align: "right", render: (r) => money(r.credit) },
                    { key: "balance", header: "Balance", align: "right", render: (r) => money(r.balance) },
                  ]} />
              )}
            </Async>
          </Section>
        </TabsContent>
      </Tabs>
    </>
  );
}
