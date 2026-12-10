"use client";

import Link from "next/link";
import { useParams } from "next/navigation";
import { ActionButton, Async, DataTable, FormDialog, KeyValues, PageHeader, Section, StatusBadge, useFetch } from "@/components/kit";
import { api } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import { PAYMENT_METHODS } from "@/lib/constants";
import { date, dateTime, money, number, pct } from "@/lib/format";
import { useDocumentOptions } from "@/lib/lookups";

type Batch = {
  id: string; financialPeriodId: string; recordDate: string; totalDistributable: number; totalProposed: number; tdsRate: number; status: string;
  accountingVerifiedBy?: string; accountingVerifiedAt?: string; legalCheckConfirmed: boolean; legalCheckNotes?: string; boardResolutionDocumentId?: string;
  approvalId?: string; declarationEntryId?: string; proposedBy: string; createdAt: string;
};
type Row = { id: string; shareholder_code: string; full_name: string; shares_held: number; share_percentage: number; proposed_amount: number; approved_amount?: number; tds_amount: number; net_amount: number; payment_status: string; payment_date?: string; transaction_reference?: string };

export default function DistributionDetailPage() {
  const { id } = useParams<{ id: string }>();
  const { hasRole } = useAuth();
  const q = useFetch<{ batch: Batch; periodName: string; rows: Row[] }>(`/api/distributions/${id}`);
  const resolutions = useDocumentOptions("BOARD_RESOLUTION", hasRole("ADMIN", "SUPER_ADMIN"));
  return (
    <Async q={q} rows={8}>
      {({ batch: b, periodName, rows }) => (
        <>
          <PageHeader
            title={`Distribution · ${periodName}`}
            description={<StatusBadge value={b.status} />}
            actions={
              <>
                {b.status === "PROPOSED" && hasRole("ACCOUNTANT") && (
                  <ActionButton variant="default" size="default" confirm="Confirm the figures reconcile with the ledger. You cannot verify a batch you proposed." run={() => api.post(`/api/distributions/${id}/verify`)} onDone={q.reload} success="Accounting verified">
                    Verify accounting
                  </ActionButton>
                )}
                {b.status === "ACCOUNTING_VERIFIED" && hasRole("ADMIN", "SUPER_ADMIN") && (
                  <FormDialog title="Legal check & submit for vote" description="Confirm statutory checks (Sec. 123 Companies Act: dividend only out of profits, after transfer to reserves as decided). Attach the Board resolution." trigger="Legal check & submit"
                    fields={[
                      { name: "boardResolutionDocumentId", label: "Board resolution", type: "select", options: resolutions, required: true, raw: true },
                      { name: "legalCheckConfirmed", label: "I confirm the legal checks were completed", type: "checkbox" },
                      { name: "notes", label: "Notes", type: "textarea" },
                    ]}
                    onSubmit={(v) => api.post(`/api/distributions/${id}/submit`, v)} onDone={q.reload} success="Submitted for shareholder vote" />
                )}
                {["PROPOSED", "ACCOUNTING_VERIFIED", "PENDING_APPROVAL"].includes(b.status) && hasRole("ACCOUNTANT", "ADMIN", "SUPER_ADMIN") && (
                  <ActionButton variant="destructive" size="default" prompt="Reason" promptRequired run={(reason) => api.post(`/api/distributions/${id}/cancel?reason=${encodeURIComponent(reason)}`)} onDone={q.reload}>Cancel</ActionButton>
                )}
              </>
            }
          />
          <div className="space-y-6">
            <Section title="Summary">
              <KeyValues cols={3} items={[
                ["Record date", date(b.recordDate)],
                ["Distributable (cap)", money(b.totalDistributable)],
                ["Proposed", money(b.totalProposed)],
                ["TDS rate", pct(b.tdsRate)],
                ["Accounting verified", b.accountingVerifiedAt ? dateTime(b.accountingVerifiedAt) : "No"],
                ["Legal check", b.legalCheckConfirmed ? "Confirmed" : "Pending"],
                ["Shareholder vote", b.approvalId ? <Link key="a" className="underline" href={`/app/approvals/${b.approvalId}`}>Open approval</Link> : "Not yet"],
                ["Declared", b.declarationEntryId ? "Yes (journal posted)" : "No"],
                ["Created", dateTime(b.createdAt)],
              ]} />
            </Section>
            <Section title="Allocation">
              <DataTable rows={rows} searchable={false}
                columns={[
                  { key: "full_name", header: "Shareholder", render: (r) => `${r.shareholder_code} · ${r.full_name}` },
                  { key: "shares_held", header: "Shares", align: "right", render: (r) => number(r.shares_held) },
                  { key: "share_percentage", header: "Share", align: "right", render: (r) => pct(r.share_percentage) },
                  { key: "proposed_amount", header: "Gross", align: "right", render: (r) => money(r.approved_amount ?? r.proposed_amount) },
                  { key: "tds_amount", header: "TDS", align: "right", render: (r) => money(r.tds_amount) },
                  { key: "net_amount", header: "Net payable", align: "right", render: (r) => <strong>{money(r.net_amount)}</strong> },
                  { key: "payment_status", header: "Status", render: (r) => <StatusBadge value={r.payment_status} /> },
                  { key: "payment_date", header: "Paid", render: (r) => dateTime(r.payment_date) },
                ]}
                actions={hasRole("ACCOUNTANT", "SUPER_ADMIN") ? (r) => r.payment_status === "APPROVED" ? (
                  <FormDialog title={`Pay ${r.full_name}`} trigger="Pay" triggerSize="xs"
                    fields={[{ name: "paymentMethod", label: "Method", type: "select", options: PAYMENT_METHODS, required: true }, { name: "reference", label: "Reference (UTR)" }]}
                    onSubmit={(v) => api.post(`/api/distributions/entries/${r.id}/pay`, v)} onDone={q.reload} success="Dividend paid" />
                ) : null : undefined} />
            </Section>
          </div>
        </>
      )}
    </Async>
  );
}
