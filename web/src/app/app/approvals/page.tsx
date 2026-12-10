"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { Async, DataTable, PageHeader, Section, StatusBadge, selectClass, useFetch } from "@/components/kit";
import { useAuth } from "@/lib/auth";
import { dateTime, label, money, pct } from "@/lib/format";
import type { Page } from "@/lib/api";
import type { ApprovalSummary } from "@/lib/types";


const TYPES = ["BUSINESS_PROPOSAL", "EXPENSE", "ASSET_PURCHASE", "SHARE_ALLOTMENT", "SHARE_TRANSFER", "SHARE_CANCELLATION", "PROFIT_DISTRIBUTION", "JOURNAL_CORRECTION", "GENERAL"];

export default function ApprovalsPage() {
  const { hasRole } = useAuth();
  const router = useRouter();
  const [status, setStatus] = useState("");
  const [type, setType] = useState("");
  const isShareholder = hasRole("SHAREHOLDER");
  const mine = useFetch<ApprovalSummary[]>(isShareholder ? "/api/approvals/pending-for-me" : null);
  const all = useFetch<Page<ApprovalSummary>>(`/api/approvals?size=200${status ? `&status=${status}` : ""}${type ? `&type=${type}` : ""}`);

  const columns = [
    { key: "title", header: "Decision", render: (r: ApprovalSummary) => <Link className="font-medium hover:underline" href={`/app/approvals/${r.id}`}>{r.title}</Link> },
    { key: "type", header: "Type", render: (r: ApprovalSummary) => label(r.type) },
    { key: "amount", header: "Amount", align: "right" as const, render: (r: ApprovalSummary) => money(r.amount) },
    { key: "progress", header: "Approve / reject / needed", render: (r: ApprovalSummary) => `${pct(r.approvalPercentage)} / ${pct(r.rejectionPercentage)} / ${pct(r.requiredPercentage)}` },
    { key: "deadline", header: "Deadline", render: (r: ApprovalSummary) => dateTime(r.deadline) },
    { key: "status", header: "Status", render: (r: ApprovalSummary) => <StatusBadge value={r.status} /> },
  ];

  return (
    <>
      <PageHeader
        title="Approvals & votes"
        description="Major decisions need weighted shareholder approval. Voting power follows recorded shareholding on the record date; a decision passes once approvals reach the required percentage."
      />
      <div className="space-y-6">
        {isShareholder && (
          <Section title="Waiting for your vote">
            <Async q={mine}>{(rows) => <DataTable rows={rows} columns={columns} searchable={false} empty="You have voted on everything open." onRowClick={(r) => router.push(`/app/approvals/${r.id}`)} />}</Async>
          </Section>
        )}
        <Section
          title="All approvals"
          actions={
            <>
              <select className={selectClass} aria-label="Status filter" value={status} onChange={(e) => setStatus(e.target.value)}>
                <option value="">All statuses</option>
                {["PENDING", "APPROVED", "REJECTED", "EXPIRED", "CANCELLED"].map((s) => <option key={s} value={s}>{label(s)}</option>)}
              </select>
              <select className={selectClass} aria-label="Type filter" value={type} onChange={(e) => setType(e.target.value)}>
                <option value="">All types</option>
                {TYPES.map((s) => <option key={s} value={s}>{label(s)}</option>)}
              </select>
            </>
          }
        >
          <Async q={all}>{(p) => <DataTable rows={p.content} columns={columns} onRowClick={(r) => router.push(`/app/approvals/${r.id}`)} />}</Async>
        </Section>
      </div>
    </>
  );
}
