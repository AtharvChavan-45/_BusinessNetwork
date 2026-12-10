"use client";

import Link from "next/link";
import { Async, DataTable, PageHeader, Section, Stat, StatusBadge, useFetch } from "@/components/kit";
import { dateTime, label, money } from "@/lib/format";
import { FinanceCharts, profitTone, type FinanceBlock } from "./common";

type AccDash = FinanceBlock & {
  trialBalanceBalanced: boolean; receivables: number; pendingExpenses: number; approvedUnpaidExpenses: number; salariesToApprove: number;
  salariesToPay: number; unverifiedTransactions: number; pendingRefunds: number; pendingCorrections: number;
  lastClosing: { run_key: string; status: string; completed_at: string }[];
  recentTransactions: { id: string; transaction_number: string; transaction_date: string; transaction_type: string; direction: string; amount: number; description?: string }[];
};

export function AccountantDashboard() {
  const q = useFetch<AccDash>("/api/dashboard/accountant");
  return (
    <>
      <PageHeader title="Accounting dashboard" description="Ledger health, items waiting for you, and this month's numbers." />
      <Async q={q} rows={8}>
        {(d) => (
          <div className="space-y-6">
            <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
              <Stat label="Revenue this month" value={money(d.monthRevenue)} />
              <Stat label="Expenses this month" value={money(d.monthExpenses)} />
              <Stat label="Net profit this month" value={money(d.monthNetProfit)} tone={profitTone(d.monthNetProfit)} />
              <Stat label="Cash & bank" value={money(d.cashAndBank)} />
            </div>
            <div className="grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-6">
              <Stat label="Trial balance" value={d.trialBalanceBalanced ? "Balanced" : "OUT OF BALANCE"} tone={d.trialBalanceBalanced ? "good" : "bad"} />
              <Stat label="Receivables" value={money(d.receivables)} />
              <Link href="/app/finance/expenses"><Stat label="Expenses to decide" value={d.pendingExpenses} tone={d.pendingExpenses ? "warn" : undefined} hint={`${d.approvedUnpaidExpenses} approved, unpaid`} /></Link>
              <Link href="/app/salaries"><Stat label="Salaries to approve" value={d.salariesToApprove} hint={`${d.salariesToPay} to pay`} /></Link>
              <Link href="/app/finance/transactions"><Stat label="Unverified transactions" value={d.unverifiedTransactions} /></Link>
              <Link href="/app/refunds"><Stat label="Pending refunds" value={d.pendingRefunds} hint={`${d.pendingCorrections} corrections`} /></Link>
            </div>
            <FinanceCharts d={d} />
            <div className="grid gap-4 lg:grid-cols-[2fr_1fr]">
              <Section title="Recent transactions">
                <DataTable
                  searchable={false}
                  pageSize={8}
                  rows={d.recentTransactions}
                  columns={[
                    { key: "transaction_number", header: "Number" },
                    { key: "transaction_date", header: "Date", render: (r) => dateTime(r.transaction_date) },
                    { key: "transaction_type", header: "Type", render: (r) => label(r.transaction_type) },
                    { key: "amount", header: "Amount", align: "right", render: (r) => <span className={r.direction === "OUT" ? "text-red-600 dark:text-red-400" : ""}>{r.direction === "OUT" ? "−" : ""}{money(r.amount)}</span> },
                  ]}
                />
              </Section>
              <Section title="Monthly closing">
                {d.lastClosing.length === 0 && <p className="text-sm text-muted-foreground">No closing has run yet.</p>}
                <ul className="space-y-2 text-sm">
                  {d.lastClosing.map((c) => (
                    <li key={c.run_key} className="flex items-center justify-between">
                      <span>{c.run_key}</span>
                      <StatusBadge value={c.status} />
                    </li>
                  ))}
                </ul>
                <p className="mt-3 text-xs text-muted-foreground">Runs automatically on the 1st of each month at 18:00 IST. Never distributes profit automatically.</p>
              </Section>
            </div>
          </div>
        )}
      </Async>
    </>
  );
}
