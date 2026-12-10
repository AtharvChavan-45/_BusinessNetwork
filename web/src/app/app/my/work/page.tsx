"use client";

import { ActionButton, Async, DataTable, FormDialog, PageHeader, Section, StatusBadge, useFetch } from "@/components/kit";
import { api } from "@/lib/api";
import { date, dateTime, money, number } from "@/lib/format";

type A = { id: string; workDescription: string; workDate: string; scheduledStart?: string; scheduledEnd?: string; workStatus: string; hoursWorked?: number; tripsCompleted?: number; eventsCompleted?: number; revenueGenerated?: number; completionNotes?: string; rejectionReason?: string };

export default function MyWorkPage() {
  const q = useFetch<A[]>("/api/workers/me/assignments");
  return (
    <>
      <PageHeader title="My work" description="Start a job, then submit what you did. An admin verifies it; only verified work counts towards pay." />
      <Section>
        <Async q={q}>
          {(rows) => (
            <DataTable rows={rows} empty="No work assigned."
              columns={[
                { key: "workDescription", header: "Work", render: (a) => <div><div>{a.workDescription}</div>{a.rejectionReason && <div className="text-xs text-destructive">Rejected: {a.rejectionReason}</div>}</div> },
                { key: "workDate", header: "Date", render: (a) => date(a.workDate) },
                { key: "scheduledStart", header: "Scheduled", render: (a) => (a.scheduledStart ? `${dateTime(a.scheduledStart)} – ${dateTime(a.scheduledEnd)}` : "—") },
                { key: "reported", header: "Reported", render: (a) => [a.hoursWorked != null && `${number(a.hoursWorked)} h`, a.tripsCompleted != null && `${a.tripsCompleted} trips`, a.eventsCompleted != null && `${a.eventsCompleted} events`, a.revenueGenerated != null && money(a.revenueGenerated)].filter(Boolean).join(" · ") || "—" },
                { key: "workStatus", header: "Status", render: (a) => <StatusBadge value={a.workStatus} /> },
              ]}
              actions={(a) => (
                <>
                  {a.workStatus === "ASSIGNED" && <ActionButton run={() => api.post(`/api/work-assignments/${a.id}/start`)} onDone={q.reload} success="Started">Start</ActionButton>}
                  {["ASSIGNED", "IN_PROGRESS", "REJECTED"].includes(a.workStatus) && (
                    <FormDialog title="Submit completed work" trigger="Submit" triggerSize="xs"
                      fields={[
                        { name: "hoursWorked", label: "Hours worked", type: "number" },
                        { name: "tripsCompleted", label: "Trips completed", type: "number" },
                        { name: "eventsCompleted", label: "Events completed", type: "number" },
                        { name: "revenueGenerated", label: "Revenue generated (₹, for commission)", type: "number" },
                        { name: "completionNotes", label: "Notes", type: "textarea" },
                      ]}
                      onSubmit={(v) => api.post(`/api/work-assignments/${a.id}/submit`, v)} onDone={q.reload} success="Submitted for verification" />
                  )}
                </>
              )} />
          )}
        </Async>
      </Section>
    </>
  );
}
