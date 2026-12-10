"use client";

import { Async, DataTable, FormDialog, PageHeader, Section, StatusBadge, runAction, useFetch } from "@/components/kit";
import { Button } from "@/components/ui/button";
import { api } from "@/lib/api";
import { LEAVE_TYPES } from "@/lib/constants";
import { date, dateTime, label, number, todayIST } from "@/lib/format";

type Att = { id: string; attendanceDate: string; checkIn?: string; checkOut?: string; hoursWorked?: number; overtimeHours?: number; attendanceStatus: string; verifiedBy?: string };
type Leave = { id: string; leaveType: string; startDate: string; endDate: string; reason?: string; status: string };

export default function MyAttendancePage() {
  const att = useFetch<Att[]>("/api/workers/me/attendance");
  const leaves = useFetch<Leave[]>("/api/workers/me/leaves");
  const today = (att.data ?? []).find((a) => a.attendanceDate === todayIST());
  return (
    <>
      <PageHeader
        title="Attendance & leave"
        description="Check in when you start and out when you finish. An admin verifies attendance before it counts for pay."
        actions={
          <>
            <Button disabled={!!today?.checkIn} onClick={async () => (await runAction(() => api.post("/api/workers/me/check-in"), "Checked in")) && att.reload()}>Check in</Button>
            <Button variant="outline" disabled={!today?.checkIn || !!today?.checkOut} onClick={async () => (await runAction(() => api.post("/api/workers/me/check-out"), "Checked out")) && att.reload()}>Check out</Button>
          </>
        }
      />
      <div className="space-y-6">
        <Section title="Attendance">
          <Async q={att}>
            {(rows) => (
              <DataTable searchable={false} rows={rows}
                columns={[
                  { key: "attendanceDate", header: "Date", render: (a) => date(a.attendanceDate) },
                  { key: "checkIn", header: "In", render: (a) => dateTime(a.checkIn) },
                  { key: "checkOut", header: "Out", render: (a) => dateTime(a.checkOut) },
                  { key: "hoursWorked", header: "Hours", align: "right", render: (a) => number(a.hoursWorked) },
                  { key: "attendanceStatus", header: "Status", render: (a) => <StatusBadge value={a.attendanceStatus} /> },
                  { key: "verifiedBy", header: "Verified", render: (a) => (a.verifiedBy ? "Yes" : <StatusBadge value="UNVERIFIED" />) },
                ]} />
            )}
          </Async>
        </Section>
        <Section title="Leave" actions={
          <FormDialog title="Request leave" trigger="Request leave" triggerSize="sm"
            fields={[
              { name: "leaveType", label: "Type", type: "select", options: LEAVE_TYPES, required: true },
              { name: "startDate", label: "From", type: "date", required: true, defaultValue: todayIST() },
              { name: "endDate", label: "To", type: "date", required: true, defaultValue: todayIST() },
              { name: "reason", label: "Reason", type: "textarea" },
            ]}
            onSubmit={(v) => api.post("/api/workers/me/leaves", v)} onDone={leaves.reload} success="Leave requested" />
        }>
          <Async q={leaves}>
            {(rows) => (
              <DataTable searchable={false} rows={rows} empty="No leave requests."
                columns={[
                  { key: "leaveType", header: "Type", render: (l) => label(l.leaveType) },
                  { key: "dates", header: "Dates", render: (l) => `${date(l.startDate)} – ${date(l.endDate)}` },
                  { key: "reason", header: "Reason", render: (l) => l.reason ?? "" },
                  { key: "status", header: "Status", render: (l) => <StatusBadge value={l.status} /> },
                ]} />
            )}
          </Async>
        </Section>
      </div>
    </>
  );
}
