"use client";

import { useState } from "react";
import { ActionButton, Async, DataTable, FormDialog, PageHeader, Section, StatusBadge, selectClass, useFetch } from "@/components/kit";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { api } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import { ATTENDANCE_STATUSES } from "@/lib/constants";
import { date, dateTime, label, money, number, todayIST } from "@/lib/format";
import { useBusinessOptions, useWorkerOptions } from "@/lib/lookups";

type Attendance = { id: string; workerId: string; attendanceDate: string; checkIn?: string; checkOut?: string; hoursWorked?: number; overtimeHours?: number; attendanceStatus: string; verifiedBy?: string; notes?: string };
type Assignment = { id: string; workerId: string; workerName: string; workDescription: string; workDate: string; scheduledStart?: string; scheduledEnd?: string; workStatus: string; hoursWorked?: number; tripsCompleted?: number; eventsCompleted?: number; revenueGenerated?: number; completionNotes?: string; rejectionReason?: string };
type Leave = { id: string; workerId: string; leaveType: string; startDate: string; endDate: string; reason?: string; status: string; createdAt: string };

export default function WorkforcePage() {
  const { hasRole } = useAuth();
  const canEdit = hasRole("ADMIN", "SUPER_ADMIN");
  const workers = useWorkerOptions();
  const biz = useBusinessOptions();
  const wName = (id: string) => workers.find((w) => w.value === id)?.label ?? id.slice(0, 8);
  const [workStatus, setWorkStatus] = useState("SUBMITTED");
  const att = useFetch<Attendance[]>("/api/attendance");
  const work = useFetch<Assignment[]>(`/api/work-assignments${workStatus ? `?status=${workStatus}` : ""}`);
  const leaves = useFetch<Leave[]>(canEdit ? "/api/leaves" : null);

  return (
    <>
      <PageHeader title="Attendance & work" description="Verified attendance and verified work are the only inputs to salary calculation." />
      <Tabs defaultValue="work">
        <TabsList>
          <TabsTrigger value="work">Work assignments</TabsTrigger>
          <TabsTrigger value="attendance">Attendance</TabsTrigger>
          {canEdit && <TabsTrigger value="leaves">Leave requests</TabsTrigger>}
        </TabsList>
        <TabsContent value="work">
          <Section
            title="Work assignments"
            actions={
              <>
                <select className={selectClass} value={workStatus} onChange={(e) => setWorkStatus(e.target.value)} aria-label="Work status">
                  <option value="">All</option>
                  {["ASSIGNED", "IN_PROGRESS", "SUBMITTED", "VERIFIED", "REJECTED", "CANCELLED"].map((s) => <option key={s} value={s}>{label(s)}</option>)}
                </select>
                {canEdit && (
                  <FormDialog title="Assign work" trigger="Assign work" triggerSize="sm"
                    fields={[
                      { name: "workerId", label: "Worker", type: "select", options: workers, required: true, raw: true },
                      { name: "businessId", label: "Business", type: "select", options: biz, raw: true },
                      { name: "workDescription", label: "Work", type: "textarea", required: true },
                      { name: "workDate", label: "Date", type: "date", defaultValue: todayIST(), required: true },
                    ]}
                    onSubmit={(v) => api.post("/api/work-assignments", v)} onDone={work.reload} />
                )}
              </>
            }
          >
            <Async q={work}>
              {(rows) => (
                <DataTable
                  rows={rows}
                  columns={[
                    { key: "workerName", header: "Worker" },
                    { key: "workDescription", header: "Work" },
                    { key: "workDate", header: "Date", render: (r) => date(r.workDate) },
                    { key: "output", header: "Reported", render: (r) => [r.hoursWorked != null && `${number(r.hoursWorked)} h`, r.tripsCompleted != null && `${r.tripsCompleted} trips`, r.eventsCompleted != null && `${r.eventsCompleted} events`, r.revenueGenerated != null && money(r.revenueGenerated)].filter(Boolean).join(" · ") || "—" },
                    { key: "completionNotes", header: "Notes", render: (r) => r.completionNotes ?? r.rejectionReason ?? "" },
                    { key: "workStatus", header: "Status", render: (r) => <StatusBadge value={r.workStatus} /> },
                  ]}
                  actions={
                    canEdit
                      ? (r) =>
                          r.workStatus === "SUBMITTED" ? (
                            <>
                              <ActionButton variant="default" run={() => api.post(`/api/work-assignments/${r.id}/verify`, { approve: true })} onDone={work.reload} success="Work verified">Verify</ActionButton>
                              <ActionButton variant="destructive" prompt="Why is this rejected?" promptRequired run={(reason) => api.post(`/api/work-assignments/${r.id}/verify`, { approve: false, reason })} onDone={work.reload}>Reject</ActionButton>
                            </>
                          ) : null
                      : undefined
                  }
                />
              )}
            </Async>
          </Section>
        </TabsContent>
        <TabsContent value="attendance">
          <Section
            title="Attendance (last 30 days)"
            actions={
              canEdit && (
                <FormDialog title="Record attendance" description="Times are IST. Recorded by an admin counts as verified." trigger="Record attendance" triggerSize="sm"
                  fields={[
                    { name: "workerId", label: "Worker", type: "select", options: workers, required: true, raw: true },
                    { name: "date", label: "Date", type: "date", defaultValue: todayIST(), required: true },
                    { name: "status", label: "Status", type: "select", options: ATTENDANCE_STATUSES, defaultValue: "PRESENT", required: true },
                    { name: "checkIn", label: "Check in", type: "datetime", showIf: (v) => ["PRESENT", "HALF_DAY"].includes(String(v.status)) },
                    { name: "checkOut", label: "Check out", type: "datetime", showIf: (v) => ["PRESENT", "HALF_DAY"].includes(String(v.status)) },
                    { name: "notes", label: "Notes" },
                  ]}
                  onSubmit={(v) => api.post("/api/attendance", v)} onDone={att.reload} />
              )
            }
          >
            <Async q={att}>
              {(rows) => (
                <DataTable
                  rows={rows}
                  columns={[
                    { key: "workerId", header: "Worker", render: (r) => wName(r.workerId) },
                    { key: "attendanceDate", header: "Date", render: (r) => date(r.attendanceDate) },
                    { key: "checkIn", header: "In", render: (r) => dateTime(r.checkIn) },
                    { key: "checkOut", header: "Out", render: (r) => dateTime(r.checkOut) },
                    { key: "hoursWorked", header: "Hours", align: "right", render: (r) => number(r.hoursWorked) },
                    { key: "overtimeHours", header: "Overtime", align: "right", render: (r) => number(r.overtimeHours) },
                    { key: "attendanceStatus", header: "Status", render: (r) => <StatusBadge value={r.attendanceStatus} /> },
                    { key: "verifiedBy", header: "Verified", render: (r) => (r.verifiedBy ? "Yes" : <StatusBadge value="UNVERIFIED" />) },
                  ]}
                  actions={
                    canEdit
                      ? (r) =>
                          !r.verifiedBy ? (
                            <FormDialog title="Verify attendance" trigger="Verify" triggerSize="xs"
                              fields={[{ name: "overtimeHours", label: "Approved overtime hours", type: "number", defaultValue: r.overtimeHours ?? 0 }]}
                              onSubmit={(v) => api.post(`/api/attendance/${r.id}/verify`, v)} onDone={att.reload} success="Attendance verified" />
                          ) : null
                      : undefined
                  }
                />
              )}
            </Async>
          </Section>
        </TabsContent>
        {canEdit && (
          <TabsContent value="leaves">
            <Section title="Leave requests">
              <Async q={leaves}>
                {(rows) => (
                  <DataTable
                    rows={rows}
                    empty="No leave requests."
                    columns={[
                      { key: "workerId", header: "Worker", render: (r) => wName(r.workerId) },
                      { key: "leaveType", header: "Type", render: (r) => label(r.leaveType) },
                      { key: "dates", header: "Dates", render: (r) => `${date(r.startDate)} – ${date(r.endDate)}` },
                      { key: "reason", header: "Reason", render: (r) => r.reason ?? "" },
                      { key: "status", header: "Status", render: (r) => <StatusBadge value={r.status} /> },
                    ]}
                    actions={(r) =>
                      r.status === "PENDING" ? (
                        <>
                          <ActionButton variant="default" run={() => api.post(`/api/leaves/${r.id}/decide`, { approve: true })} onDone={leaves.reload}>Approve</ActionButton>
                          <ActionButton variant="destructive" run={() => api.post(`/api/leaves/${r.id}/decide`, { approve: false })} onDone={leaves.reload}>Reject</ActionButton>
                        </>
                      ) : null
                    }
                  />
                )}
              </Async>
            </Section>
          </TabsContent>
        )}
      </Tabs>
    </>
  );
}
