"use client";

import { T } from "@/lib/i18n";
import Link from "next/link";
import { Async, DataTable, FormDialog, PageHeader, Section, StatusBadge, useFetch } from "@/components/kit";
import { BookingActions } from "@/components/booking/booking-actions";
import { LinkButton } from "@/components/link-button";
import { api, type Page } from "@/lib/api";
import { COMPLAINT_TYPES_CUSTOMER } from "@/lib/constants";
import { dateTime, money } from "@/lib/format";
import type { Booking } from "@/lib/types";

export default function MyBookingsPage() {
  const q = useFetch<Page<Booking>>("/api/bookings?size=200");
  return (
    <>
      <PageHeader title="My bookings" description="Pay, cancel, download invoices or raise an issue." actions={<LinkButton href="/services"><T>Book a service</T></LinkButton>} />
      <Section>
        <Async q={q}>
          {(p) => (
            <DataTable
              rows={p.content}
              empty="You have no bookings yet."
              columns={[
                { key: "bookingNumber", header: "Booking", render: (b) => <Link className="font-medium hover:underline" href={`/app/bookings/${b.id}`}>{b.bookingNumber}</Link> },
                { key: "businessName", header: "Service by" },
                { key: "items", header: "Services", render: (b) => b.items.map((i) => i.serviceName).join(", ") },
                { key: "serviceStart", header: "When", render: (b) => dateTime(b.serviceStart) },
                { key: "totalAmount", header: "Total", align: "right", render: (b) => money(b.totalAmount) },
                { key: "balanceDue", header: "Due", align: "right", render: (b) => money(b.balanceDue) },
                { key: "bookingStatus", header: "Status", render: (b) => <StatusBadge value={b.bookingStatus} /> },
                { key: "paymentStatus", header: "Payment", render: (b) => <StatusBadge value={b.paymentStatus} /> },
              ]}
              actions={(b) => (
                <>
                  <BookingActions compact b={b} onDone={q.reload} />
                  <FormDialog
                    title={`Report a problem · ${b.bookingNumber}`}
                    trigger="Complain"
                    triggerVariant="ghost"
                    triggerSize="xs"
                    fields={[
                      { name: "complaintType", label: "Type", type: "select", options: COMPLAINT_TYPES_CUSTOMER, required: true },
                      { name: "priority", label: "Priority", type: "select", options: ["LOW", "MEDIUM", "HIGH"], defaultValue: "MEDIUM" },
                      { name: "subject", label: "Subject", required: true },
                      { name: "description", label: "What happened?", type: "textarea", required: true },
                    ]}
                    onSubmit={(v) => api.post("/api/complaints", { ...v, complainantType: "CUSTOMER", bookingId: b.id })}
                    success="Complaint submitted"
                  />
                </>
              )}
            />
          )}
        </Async>
      </Section>
    </>
  );
}
