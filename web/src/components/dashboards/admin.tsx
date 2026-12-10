"use client";

import Link from "next/link";
import { Async, DataTable, PageHeader, Section, Stat, StatusBadge, useFetch } from "@/components/kit";
import { dateTime, label, money } from "@/lib/format";
import { FinanceCharts, profitTone, type FinanceBlock } from "./common";

type AdminDash = FinanceBlock & {
  users: number; customers: number; activeWorkers: number; activeBusinesses: number; bookingsToday: number; pendingBookings: number;
  pendingApprovals: number; openComplaints: number; pendingRefunds: number; pendingLeaves: number; unverifiedWork: number; maintenanceDue: number;
  bookingStatus: { status: string; count: number }[];
  upcomingBookings: { id: string; booking_number: string; service_start: string; booking_status: string; total_amount?: number; business?: string; customer?: string }[];
};

export function AdminDashboard() {
  const q = useFetch<AdminDash>("/api/dashboard/admin");
  return (
    <>
      <PageHeader title="Operations dashboard" description="Company-wide view of bookings, people, approvals and money." />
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
              <Link href="/app/bookings"><Stat label="Pending bookings" value={d.pendingBookings} tone={d.pendingBookings ? "warn" : undefined} /></Link>
              <Link href="/app/approvals"><Stat label="Open votes" value={d.pendingApprovals} tone={d.pendingApprovals ? "warn" : undefined} /></Link>
              <Link href="/app/complaints"><Stat label="Open complaints" value={d.openComplaints} tone={d.openComplaints ? "warn" : undefined} /></Link>
              <Link href="/app/refunds"><Stat label="Pending refunds" value={d.pendingRefunds} /></Link>
              <Link href="/app/workforce"><Stat label="Work to verify" value={d.unverifiedWork} /></Link>
              <Link href="/app/assets"><Stat label="Maintenance due" value={d.maintenanceDue} tone={d.maintenanceDue ? "warn" : undefined} /></Link>
            </div>
            <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
              <Stat label="Active businesses" value={d.activeBusinesses} />
              <Stat label="Active workers" value={d.activeWorkers} />
              <Stat label="Customers" value={d.customers} />
              <Stat label="Bookings today" value={d.bookingsToday} />
            </div>
            <FinanceCharts d={d} />
            <div className="grid gap-4 lg:grid-cols-[2fr_1fr]">
              <Section title="Upcoming bookings">
                <DataTable
                  searchable={false}
                  pageSize={8}
                  rows={d.upcomingBookings}
                  columns={[
                    { key: "booking_number", header: "Booking", render: (r) => <Link className="underline-offset-4 hover:underline" href={`/app/bookings/${r.id}`}>{r.booking_number}</Link> },
                    { key: "customer", header: "Customer", render: (r) => r.customer ?? "—" },
                    { key: "business", header: "Business", render: (r) => r.business ?? "—" },
                    { key: "service_start", header: "Starts", render: (r) => dateTime(r.service_start) },
                    { key: "booking_status", header: "Status", render: (r) => <StatusBadge value={r.booking_status} /> },
                  ]}
                  empty="No upcoming bookings."
                />
              </Section>
              <Section title="Bookings by status">
                <ul className="space-y-2 text-sm">
                  {d.bookingStatus.map((b) => (
                    <li key={b.status} className="flex items-center justify-between">
                      <span>{label(b.status)}</span>
                      <span className="font-medium tabular-nums">{b.count}</span>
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
