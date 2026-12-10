"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { Async, DataTable, PageHeader, Section, StatusBadge, selectClass, useFetch } from "@/components/kit";
import { BookingActions } from "@/components/booking/booking-actions";
import { LinkButton } from "@/components/link-button";
import { Input } from "@/components/ui/input";
import type { Page } from "@/lib/api";
import { BOOKING_STATUSES } from "@/lib/constants";
import { dateTime, label, money } from "@/lib/format";
import { useBusinessOptions } from "@/lib/lookups";
import type { Booking } from "@/lib/types";

export default function BookingsPage() {
  const [status, setStatus] = useState("");
  const [businessId, setBusinessId] = useState("");
  const [qText, setQText] = useState("");
  const [q, setQ] = useState("");
  useEffect(() => {
    const t = setTimeout(() => setQ(qText), 350);
    return () => clearTimeout(t);
  }, [qText]);
  const biz = useBusinessOptions();
  const params = new URLSearchParams({ size: "200" });
  if (status) params.set("status", status);
  if (businessId) params.set("businessId", businessId);
  if (q) params.set("q", q);
  const list = useFetch<Page<Booking>>(`/api/bookings?${params}`);

  return (
    <>
      <PageHeader
        title="Bookings"
        description="Confirm, run and complete bookings. Assets are reserved at booking time, so double-booking is impossible."
        actions={<LinkButton href="/services">New booking</LinkButton>}
      />
      <Section>
        <div className="mb-4 flex flex-wrap gap-2">
          <Input className="w-56" placeholder="Booking no. / customer…" value={qText} onChange={(e) => setQText(e.target.value)} aria-label="Search bookings" />
          <select className={`${selectClass} w-48`} value={status} onChange={(e) => setStatus(e.target.value)} aria-label="Status">
            <option value="">All statuses</option>
            {BOOKING_STATUSES.map((s) => <option key={s} value={s}>{label(s)}</option>)}
          </select>
          <select className={`${selectClass} w-64`} value={businessId} onChange={(e) => setBusinessId(e.target.value)} aria-label="Business">
            <option value="">All businesses</option>
            {biz.map((b) => <option key={b.value} value={b.value}>{b.label}</option>)}
          </select>
        </div>
        <Async q={list}>
          {(p) => (
            <DataTable
              searchable={false}
              rows={p.content}
              columns={[
                { key: "bookingNumber", header: "Booking", render: (b) => <Link className="font-medium hover:underline" href={`/app/bookings/${b.id}`}>{b.bookingNumber}</Link> },
                { key: "customerName", header: "Customer" },
                { key: "businessName", header: "Business" },
                { key: "serviceStart", header: "Starts", render: (b) => dateTime(b.serviceStart) },
                { key: "totalAmount", header: "Total", align: "right", render: (b) => money(b.totalAmount) },
                { key: "balanceDue", header: "Due", align: "right", render: (b) => money(b.balanceDue) },
                { key: "bookingStatus", header: "Status", render: (b) => <StatusBadge value={b.bookingStatus} /> },
                { key: "paymentStatus", header: "Payment", render: (b) => <StatusBadge value={b.paymentStatus} /> },
              ]}
              actions={(b) => <BookingActions compact b={b} onDone={list.reload} />}
            />
          )}
        </Async>
      </Section>
    </>
  );
}
