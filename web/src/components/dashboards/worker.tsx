"use client";

import { T } from "@/lib/i18n";
import { Async, DataTable, PageHeader, Section, Stat, StatusBadge, runAction, useFetch } from "@/components/kit";
import { LinkButton } from "@/components/link-button";
import { Button } from "@/components/ui/button";
import { api } from "@/lib/api";
import { date, dateTime, label, money, number } from "@/lib/format";

type WDash = {
  profile: { id: string; employee_code: string; designation: string; salary_type: string; base_rate: number } | null;
  todayAssignments: { id: string; work_description: string; scheduled_start: string; scheduled_end: string; work_status: string }[];
  upcomingAssignments: number;
  todayAttendance: { check_in?: string; check_out?: string; attendance_status?: string }[];
  monthDaysPresent: number; monthHours: number;
  recentSalaries: { id: string; period_start: string; period_end: string; total_salary: number; payment_status: string }[];
  pendingLeaves: number;
};

export function WorkerDashboard() {
  const q = useFetch<WDash>("/api/dashboard/worker");
  const earn = useFetch<{ estimatedTotal: number; explanation: string }>("/api/workers/me/earnings");
  return (
    <>
      <PageHeader title="My work" description="Today's jobs, attendance and pay." />
      <Async q={q} rows={6}>
        {(d) => {
          const att = d.todayAttendance[0];
          return (
            <div className="space-y-6">
              <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
                <Stat label="Role" value={d.profile?.designation ?? "—"} hint={d.profile ? `${d.profile.employee_code} · ${label(d.profile.salary_type)} · ${money(d.profile.base_rate)}` : undefined} />
                <Stat label="Days present (month)" value={d.monthDaysPresent} hint={`${number(d.monthHours)} hours`} />
                <Stat label="Estimated earnings (month)" value={money(earn.data?.estimatedTotal)} hint={earn.data?.explanation} />
                <Stat label="Upcoming jobs" value={d.upcomingAssignments} hint={`${d.pendingLeaves} leave requests pending`} />
              </div>
              <Section
                title="Attendance today"
                actions={
                  <>
                    <Button size="sm" disabled={!!att?.check_in} onClick={async () => (await runAction(() => api.post("/api/workers/me/check-in"), "Checked in")) && q.reload()}>
                      Check in
                    </Button>
                    <Button size="sm" variant="outline" disabled={!att?.check_in || !!att?.check_out} onClick={async () => (await runAction(() => api.post("/api/workers/me/check-out"), "Checked out")) && q.reload()}>
                      Check out
                    </Button>
                  </>
                }
              >
                <p className="text-sm">
                  {att ? <>In {dateTime(att.check_in)} {att.check_out && <>· Out {dateTime(att.check_out)}</>} · <StatusBadge value={att.attendance_status} /></> : "Not checked in yet."}
                </p>
              </Section>
              <Section title="Today's assignments" actions={<LinkButton size="sm" variant="outline" href="/app/my/work"><T>All my work</T></LinkButton>}>
                <DataTable
                  searchable={false}
                  rows={d.todayAssignments}
                  empty="No work assigned for today."
                  columns={[
                    { key: "work_description", header: "Work" },
                    { key: "scheduled_start", header: "From", render: (r) => dateTime(r.scheduled_start) },
                    { key: "scheduled_end", header: "To", render: (r) => dateTime(r.scheduled_end) },
                    { key: "work_status", header: "Status", render: (r) => <StatusBadge value={r.work_status} /> },
                  ]}
                />
              </Section>
              <Section title="Recent salary" actions={<LinkButton size="sm" variant="outline" href="/app/my/pay"><T>Earnings & salary</T></LinkButton>}>
                <DataTable
                  searchable={false}
                  rows={d.recentSalaries}
                  empty="No salary records yet."
                  columns={[
                    { key: "period", header: "Period", render: (r) => `${date(r.period_start)} – ${date(r.period_end)}` },
                    { key: "total_salary", header: "Amount", align: "right", render: (r) => money(r.total_salary) },
                    { key: "payment_status", header: "Status", render: (r) => <StatusBadge value={r.payment_status} /> },
                  ]}
                />
              </Section>
            </div>
          );
        }}
      </Async>
    </>
  );
}
