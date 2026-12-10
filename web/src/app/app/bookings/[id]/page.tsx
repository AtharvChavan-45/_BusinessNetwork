"use client";

import { useParams } from "next/navigation";
import { Async, DataTable, KeyValues, PageHeader, Section, StatusBadge, useFetch } from "@/components/kit";
import { BookingActions } from "@/components/booking/booking-actions";
import type { Page } from "@/lib/api";
import { dateTime, label, money, number } from "@/lib/format";
import type { Booking } from "@/lib/types";

type Payment = { id: string; paymentNumber: string; amount: number; refundedAmount: number; paymentMethod: string; gatewayReference?: string; paymentStatus: string; paymentDate?: string; bookingId: string };

export default function BookingDetailPage() {
  const { id } = useParams<{ id: string }>();
  const q = useFetch<Booking>(`/api/bookings/${id}`);
  const pays = useFetch<Page<Payment>>(`/api/payments?size=200&bookingId=${id}`);
  return (
    <Async q={q} rows={8}>
      {(b) => (
        <>
          <PageHeader
            title={b.bookingNumber}
            description={<>{b.businessName} · <StatusBadge value={b.bookingStatus} /> <StatusBadge value={b.paymentStatus} /></>}
            actions={<BookingActions b={b} onDone={() => { q.reload(); pays.reload(); }} />}
          />
          <div className="space-y-6">
            <Section title="Booking">
              <KeyValues
                cols={3}
                items={[
                  ["Customer", `${b.customerName} · ${b.customerPhone ?? ""}`],
                  ["Starts", dateTime(b.serviceStart)],
                  ["Ends", dateTime(b.serviceEnd)],
                  ["Location", b.eventLocation],
                  ["Total", money(b.totalAmount)],
                  ["Paid", money(b.amountPaid)],
                  ["Refunded", money(b.amountRefunded)],
                  ["Balance due", money(b.balanceDue)],
                  ["Created", dateTime(b.createdAt)],
                  ["Notes", b.notes],
                  ...(b.cancellationReason ? ([["Cancellation reason", b.cancellationReason]] as [string, string][]) : []),
                ]}
              />
            </Section>
            <Section title="Items">
              <DataTable
                searchable={false}
                rows={b.items.map((it, i) => ({ ...it, id: String(i) }))}
                columns={[
                  { key: "serviceName", header: "Service" },
                  { key: "pricingType", header: "Model", render: (it) => label(it.pricingType) },
                  { key: "quantity", header: "Qty", align: "right" },
                  { key: "billableUnits", header: "Billable units", align: "right", render: (it) => number(it.billableUnits) },
                  { key: "unitPrice", header: "Unit price", align: "right", render: (it) => money(it.unitPrice) },
                  { key: "subtotal", header: "Subtotal", align: "right", render: (it) => money(it.subtotal) },
                ]}
              />
            </Section>
            <div className="grid gap-6 lg:grid-cols-2">
              <Section title="Assigned workers">
                <DataTable
                  searchable={false}
                  rows={b.assignments ?? []}
                  empty="No workers assigned."
                  columns={[
                    { key: "workerName", header: "Worker", render: (w) => `${w.employeeCode} · ${w.workerName}` },
                    { key: "assignedAt", header: "Assigned", render: (w) => dateTime(w.assignedAt) },
                    { key: "status", header: "Status", render: (w) => <StatusBadge value={w.status} /> },
                  ]}
                />
              </Section>
              <Section title="Payments">
                <Async q={pays}>
                  {(p) => (
                    <DataTable
                      searchable={false}
                      rows={p.content.filter((x) => x.bookingId === b.id)}
                      empty="No payments yet."
                      columns={[
                        { key: "paymentNumber", header: "Payment" },
                        { key: "paymentMethod", header: "Method", render: (x) => label(x.paymentMethod) },
                        { key: "amount", header: "Amount", align: "right", render: (x) => money(x.amount) },
                        { key: "paymentStatus", header: "Status", render: (x) => <StatusBadge value={x.paymentStatus} /> },
                      ]}
                    />
                  )}
                </Async>
              </Section>
            </div>
          </div>
        </>
      )}
    </Async>
  );
}
