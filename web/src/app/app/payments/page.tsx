"use client";

import Link from "next/link";
import { useState } from "react";
import { Async, DataTable, FormDialog, PageHeader, Section, StatusBadge, selectClass, useFetch } from "@/components/kit";
import { api, type Page } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import { dateTime, label, money } from "@/lib/format";

type Payment = { id: string; paymentNumber: string; bookingId: string; bookingNumber: string; amount: number; refundedAmount: number; paymentMethod: string; gateway?: string; gatewayReference?: string; paymentStatus: string; paymentDate?: string; createdAt: string };

export default function PaymentsPage() {
  const { hasRole } = useAuth();
  const [status, setStatus] = useState("");
  const q = useFetch<Page<Payment>>(`/api/payments?size=200${status ? `&status=${status}` : ""}`);
  return (
    <>
      <PageHeader title="Payments" description="Customer receipts from all channels. Online payments are verified by gateway signature or webhook before they count." />
      <Section
        actions={
          <select className={selectClass} value={status} onChange={(e) => setStatus(e.target.value)} aria-label="Status">
            <option value="">All statuses</option>
            {["CREATED", "SUCCESS", "FAILED", "PARTIALLY_REFUNDED", "REFUNDED"].map((s) => <option key={s} value={s}>{label(s)}</option>)}
          </select>
        }
      >
        <Async q={q}>
          {(p) => (
            <DataTable
              rows={p.content}
              columns={[
                { key: "paymentNumber", header: "Payment" },
                { key: "bookingNumber", header: "Booking", render: (x) => <Link className="hover:underline" href={`/app/bookings/${x.bookingId}`}>{x.bookingNumber}</Link> },
                { key: "paymentDate", header: "Date", render: (x) => dateTime(x.paymentDate ?? x.createdAt) },
                { key: "paymentMethod", header: "Method", render: (x) => label(x.paymentMethod) },
                { key: "gatewayReference", header: "Reference", render: (x) => x.gatewayReference ?? "—" },
                { key: "amount", header: "Amount", align: "right", render: (x) => money(x.amount) },
                { key: "refundedAmount", header: "Refunded", align: "right", render: (x) => money(x.refundedAmount) },
                { key: "paymentStatus", header: "Status", render: (x) => <StatusBadge value={x.paymentStatus} /> },
              ]}
              actions={(x) =>
                ["SUCCESS", "PARTIALLY_REFUNDED"].includes(x.paymentStatus) && hasRole("CUSTOMER", "ACCOUNTANT", "ADMIN", "SUPER_ADMIN") ? (
                  <FormDialog
                    title={`Request refund · ${x.paymentNumber}`}
                    description="A different staff member must approve the refund before it is processed."
                    trigger="Refund"
                    triggerVariant="outline"
                    triggerSize="xs"
                    fields={[
                      { name: "amount", label: "Amount (₹)", type: "number", required: true, defaultValue: Number(x.amount) - Number(x.refundedAmount) },
                      { name: "reason", label: "Reason", type: "textarea", required: true },
                    ]}
                    onSubmit={(v) => api.post("/api/refunds", { ...v, paymentId: x.id })}
                    onDone={q.reload}
                    success="Refund requested"
                  />
                ) : null
              }
            />
          )}
        </Async>
      </Section>
    </>
  );
}
