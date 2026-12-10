"use client";

import Link from "next/link";
import { ActionButton, Async, DataTable, Notice, PageHeader, Section, StatusBadge, useFetch } from "@/components/kit";
import { api } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import { dateTime, money } from "@/lib/format";

type Refund = { id: string; refundNumber: string; paymentId: string; bookingId: string; refundAmount: number; refundReason: string; refundReference?: string; approvedAt?: string; refundStatus: string; refundDate?: string; requestedBy: string; rejectionReason?: string; createdAt: string };

export default function RefundsPage() {
  const { hasRole, user } = useAuth();
  const staff = hasRole("ACCOUNTANT", "ADMIN", "SUPER_ADMIN");
  const canProcess = hasRole("ACCOUNTANT", "SUPER_ADMIN");
  const q = useFetch<Refund[]>("/api/refunds");
  return (
    <>
      <PageHeader
        title="Refunds"
        description="Requested → approved by someone other than the requester → processed (gateway refund or recorded bank/UPI/cash reference). Processing posts a reversing journal entry."
      />
      {hasRole("CUSTOMER") && <div className="mb-4"><Notice>To request a refund, open <Link className="underline" href="/app/my/bookings">My bookings</Link> or Payments and choose Refund on a successful payment.</Notice></div>}
      <Section>
        <Async q={q}>
          {(rows) => (
            <DataTable rows={rows} empty="No refunds."
              columns={[
                { key: "refundNumber", header: "Refund", render: (r) => <span className="font-medium">{r.refundNumber}</span> },
                { key: "bookingId", header: "Booking", render: (r) => <Link className="hover:underline" href={`/app/bookings/${r.bookingId}`}>View</Link> },
                { key: "refundAmount", header: "Amount", align: "right", render: (r) => money(r.refundAmount) },
                { key: "refundReason", header: "Reason" },
                { key: "createdAt", header: "Requested", render: (r) => dateTime(r.createdAt) },
                { key: "refundReference", header: "Reference", render: (r) => r.refundReference ?? "—" },
                { key: "refundStatus", header: "Status", render: (r) => <StatusBadge value={r.refundStatus} /> },
              ]}
              actions={(r) => (
                <>
                  {staff && r.refundStatus === "REQUESTED" && r.requestedBy !== user?.id && (
                    <>
                      <ActionButton variant="default" confirm={`Approve refund of ${money(r.refundAmount)}?`} run={() => api.post(`/api/refunds/${r.id}/decision`, { approve: true })} onDone={q.reload} success="Refund approved">Approve</ActionButton>
                      <ActionButton variant="destructive" prompt="Reason" promptRequired run={(reason) => api.post(`/api/refunds/${r.id}/decision`, { approve: false, reason })} onDone={q.reload}>Reject</ActionButton>
                    </>
                  )}
                  {canProcess && r.refundStatus === "APPROVED" && (
                    <ActionButton variant="default" prompt="Refund reference (UTR / UPI ref). Leave blank for gateway payments — the gateway refund is triggered automatically."
                      run={(reference) => api.post(`/api/refunds/${r.id}/process`, { reference: reference || null })} onDone={q.reload} success="Refund processed">Process</ActionButton>
                  )}
                </>
              )} />
          )}
        </Async>
      </Section>
    </>
  );
}
