"use client";

import Link from "next/link";
import { Async, DataTable, PageHeader, Section, Stat, StatusBadge, useFetch } from "@/components/kit";
import { LinkButton } from "@/components/link-button";
import { dateTime, money } from "@/lib/format";
import { useT } from "@/lib/i18n";

type CDash = {
  profile: { id: string; customer_code: string; full_name: string } | null;
  upcomingBookings: { id: string; booking_number: string; service_start: string; booking_status: string; payment_status: string; total_amount: number; amount_paid: number; business_name: string }[];
  totalBookings: number; totalPaid: number; outstanding: number; openComplaints: number;
};

export function CustomerDashboard() {
  const q = useFetch<CDash>("/api/dashboard/customer");
  const { t } = useT();
  return (
    <>
      <PageHeader
        title={q.data?.profile ? t("Welcome, {name}", { name: q.data.profile.full_name }) : "Welcome"}
        description="Your bookings and payments."
        actions={<LinkButton href="/services">{t("Book a service")}</LinkButton>}
      />
      <Async q={q} rows={5}>
        {(d) => (
          <div className="space-y-6">
            <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
              <Stat label="Bookings" value={d.totalBookings} />
              <Stat label="Total paid" value={money(d.totalPaid)} />
              <Stat label="Outstanding" value={money(d.outstanding)} tone={d.outstanding > 0 ? "warn" : undefined} />
              <Link href="/app/complaints"><Stat label="Open complaints" value={d.openComplaints} /></Link>
            </div>
            <Section title="Recent and upcoming bookings" actions={<LinkButton size="sm" variant="outline" href="/app/my/bookings">{t("All bookings")}</LinkButton>}>
              <DataTable
                searchable={false}
                rows={d.upcomingBookings}
                empty="No bookings yet."
                columns={[
                  { key: "booking_number", header: "Booking" },
                  { key: "business_name", header: "Service by" },
                  { key: "service_start", header: "When", render: (r) => dateTime(r.service_start) },
                  { key: "total_amount", header: "Total", align: "right", render: (r) => money(r.total_amount) },
                  { key: "booking_status", header: "Status", render: (r) => <StatusBadge value={r.booking_status} /> },
                  { key: "payment_status", header: "Payment", render: (r) => <StatusBadge value={r.payment_status} /> },
                ]}
              />
            </Section>
          </div>
        )}
      </Async>
    </>
  );
}
