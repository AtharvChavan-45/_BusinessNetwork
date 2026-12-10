"use client";

import Link from "next/link";
import { Async, DataTable, KeyValues, PageHeader, Section, StatusBadge, useFetch } from "@/components/kit";
import type { Page } from "@/lib/api";
import { date, dateTime, label, money, number, pct } from "@/lib/format";
import type { HoldingHistory, Investment, Shareholder, ShareTxn } from "@/lib/types-shareholder";

type MyVote = { approvalId: string; title: string; type: string; choice: string; votingPower: number; votedAt: string; outcome: string };

export default function MyHoldingsPage() {
  const me = useFetch<Shareholder>("/api/shareholders/me");
  const sid = me.data?.id;
  const hist = useFetch<HoldingHistory[]>(sid ? `/api/ownership/history?shareholderId=${sid}` : null);
  const inv = useFetch<Investment[]>(sid ? `/api/investments?shareholderId=${sid}` : null);
  const txns = useFetch<ShareTxn[]>(sid ? `/api/share-transactions?shareholderId=${sid}` : null);
  const votes = useFetch<Page<MyVote>>("/api/approvals/my-votes?size=100");
  return (
    <Async q={me}>
      {(s) => (
        <>
          <PageHeader title="My shareholding" description={`${s.shareholderCode} · member since ${date(s.joinedAt)}`} />
          <div className="space-y-6">
            <Section>
              <KeyValues cols={3} items={[
                ["Shares held", number(s.totalShares)], ["Ownership", pct(s.ownershipPercent)], ["Voting power", pct(s.votingPercent)],
                ["Total invested", money(s.totalInvested)], ["PAN", s.panMasked ?? "Not recorded"], ["Status", <StatusBadge key="s" value={s.status} />],
              ]} />
            </Section>
            <Section title="Share certificates & allotments">
              <Async q={txns}>
                {(rows) => (
                  <DataTable searchable={false} rows={rows}
                    columns={[
                      { key: "transactionType", header: "Type", render: (t) => label(t.transactionType) },
                      { key: "numberOfShares", header: "Shares", align: "right", render: (t) => number(t.numberOfShares) },
                      { key: "pricePerShare", header: "Price", align: "right", render: (t) => money(t.pricePerShare) },
                      { key: "certificateNumber", header: "Certificate", render: (t) => t.certificateNumber ?? "—" },
                      { key: "distinctive", header: "Distinctive nos.", render: (t) => (t.distinctiveFrom ? `${t.distinctiveFrom}–${t.distinctiveTo}` : "—") },
                      { key: "effectiveDate", header: "Effective", render: (t) => date(t.effectiveDate) },
                      { key: "status", header: "Status", render: (t) => <StatusBadge value={t.status} /> },
                    ]} />
                )}
              </Async>
            </Section>
            <div className="grid gap-6 lg:grid-cols-2">
              <Section title="Investments">
                <Async q={inv}>
                  {(rows) => (
                    <DataTable searchable={false} rows={rows}
                      columns={[
                        { key: "investmentType", header: "Type", render: (i) => label(i.investmentType) },
                        { key: "amount", header: "Amount", align: "right", render: (i) => money(i.amount) },
                        { key: "investmentDate", header: "Date", render: (i) => dateTime(i.investmentDate) },
                        { key: "status", header: "Status", render: (i) => <StatusBadge value={i.status} /> },
                      ]} />
                  )}
                </Async>
              </Section>
              <Section title="Holding history">
                <Async q={hist}>
                  {(rows) => (
                    <DataTable searchable={false} rows={rows.map((h, i) => ({ ...h, id: String(i) }))}
                      columns={[
                        { key: "numberOfShares", header: "Shares", align: "right", render: (h) => number(h.numberOfShares) },
                        { key: "effectiveFrom", header: "From", render: (h) => date(h.effectiveFrom) },
                        { key: "effectiveTo", header: "To", render: (h) => (h.effectiveTo ? date(h.effectiveTo) : "Current") },
                      ]} />
                  )}
                </Async>
              </Section>
            </div>
            <Section title="My votes" description="Votes are final and recorded in the tamper-evident audit chain.">
              <Async q={votes}>
                {(p) => (
                  <DataTable searchable={false} rows={p.content.map((v, i) => ({ ...v, id: String(i) }))} empty="You have not voted yet."
                    columns={[
                      { key: "title", header: "Decision", render: (v) => <Link className="hover:underline" href={`/app/approvals/${v.approvalId}`}>{v.title}</Link> },
                      { key: "choice", header: "My vote", render: (v) => label(v.choice) },
                      { key: "votingPower", header: "Weight", align: "right", render: (v) => pct(v.votingPower) },
                      { key: "votedAt", header: "When", render: (v) => dateTime(v.votedAt) },
                      { key: "outcome", header: "Outcome", render: (v) => <StatusBadge value={v.outcome} /> },
                    ]} />
                )}
              </Async>
            </Section>
          </div>
        </>
      )}
    </Async>
  );
}
