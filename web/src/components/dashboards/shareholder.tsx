"use client";

import { T } from "@/lib/i18n";
import Link from "next/link";
import { Async, DataTable, Notice, PageHeader, Section, Stat, StatusBadge, useFetch } from "@/components/kit";
import { ShareBars } from "@/components/charts";
import { LinkButton } from "@/components/link-button";
import { date, dateTime, label, money, number, pct } from "@/lib/format";
import { FinanceCharts, profitTone, type FinanceBlock } from "./common";

type Holder = { shareholderId: string; shareholderCode: string; name: string; totalShares: number; votingShares: number; ownershipPercent: number; votingPercent: number; dividendPercent: number; paidUpValue: number };
type ShDash = FinanceBlock & {
  capTable: { asOf: string; totalShares: number; paidUpCapital: number; holders: Holder[] };
  me?: Holder; myInvestments?: number; myDividendsPaid?: number;
  pendingVotes?: { id: string; approval_type: string; title: string; amount?: number; deadline: string; current_approval_percentage: number; required_percentage: number }[];
  activeBusinesses: { id: string; business_name: string; status: string }[];
  recentApprovals: { id: string; approval_type: string; title: string; status: string; current_approval_percentage: number; completed_at?: string }[];
};

export function ShareholderDashboard() {
  const q = useFetch<ShDash>("/api/dashboard/shareholder");
  return (
    <>
      <PageHeader title="Shareholder dashboard" description="Your stake, open votes and how the company is doing." />
      <Async q={q} rows={8}>
        {(d) => (
          <div className="space-y-6">
            {d.pendingVotes && d.pendingVotes.length > 0 && (
              <Notice tone="warn">
                You have {d.pendingVotes.length} open vote{d.pendingVotes.length > 1 ? "s" : ""}.{" "}
                <Link className="font-medium underline" href="/app/approvals">Review and vote</Link>
              </Notice>
            )}
            {d.me && (
              <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
                <Stat label="My shares" value={number(d.me.totalShares)} hint={`${d.me.shareholderCode}`} />
                <Stat label="Ownership" value={pct(d.me.ownershipPercent)} hint={`Voting power ${pct(d.me.votingPercent)}`} />
                <Stat label="Invested" value={money(d.myInvestments)} hint={`Paid-up value ${money(d.me.paidUpValue)}`} />
                <Stat label="Dividends received" value={money(d.myDividendsPaid)} />
              </div>
            )}
            <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
              <Stat label="Company revenue (month)" value={money(d.monthRevenue)} />
              <Stat label="Company expenses (month)" value={money(d.monthExpenses)} />
              <Stat label="Net profit (month)" value={money(d.monthNetProfit)} tone={profitTone(d.monthNetProfit)} />
              <Stat label="Cash & bank" value={money(d.cashAndBank)} />
            </div>
            <div className="grid gap-4 lg:grid-cols-2">
              <Section title="Ownership" description={`As of ${date(d.capTable.asOf)} · ${number(d.capTable.totalShares)} shares · paid-up ${money(d.capTable.paidUpCapital)}`}>
                <ShareBars rows={d.capTable.holders.map((h) => ({ label: h.name, value: Number(h.ownershipPercent), detail: `${number(h.totalShares)} sh` }))} />
              </Section>
              <Section title="Open votes" actions={<LinkButton size="sm" variant="outline" href="/app/approvals"><T>All approvals</T></LinkButton>}>
                <DataTable
                  searchable={false}
                  rows={d.pendingVotes ?? []}
                  empty="Nothing waiting for your vote."
                  columns={[
                    { key: "title", header: "Decision", render: (r) => <Link className="hover:underline" href={`/app/approvals/${r.id}`}>{r.title}</Link> },
                    { key: "progress", header: "Approved", render: (r) => `${pct(r.current_approval_percentage)} / ${pct(r.required_percentage)}` },
                    { key: "deadline", header: "Deadline", render: (r) => dateTime(r.deadline) },
                  ]}
                />
              </Section>
            </div>
            <FinanceCharts d={d} />
            <div className="grid gap-4 lg:grid-cols-2">
              <Section title="Recent decisions">
                <DataTable
                  searchable={false}
                  pageSize={6}
                  rows={d.recentApprovals}
                  columns={[
                    { key: "title", header: "Decision", render: (r) => <Link className="hover:underline" href={`/app/approvals/${r.id}`}>{r.title}</Link> },
                    { key: "approval_type", header: "Type", render: (r) => label(r.approval_type) },
                    { key: "status", header: "Result", render: (r) => <StatusBadge value={r.status} /> },
                  ]}
                />
              </Section>
              <Section title="Active businesses">
                <ul className="space-y-2 text-sm">
                  {d.activeBusinesses.map((b) => (
                    <li key={b.id} className="flex items-center justify-between">
                      <span>{b.business_name}</span>
                      <StatusBadge value={b.status} />
                    </li>
                  ))}
                </ul>
              </Section>
            </div>
          </div>
        )}
      </Async>
    </>
  );
}
