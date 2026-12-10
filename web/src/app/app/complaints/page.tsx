"use client";

import { useState } from "react";
import { ActionButton, Async, DataTable, FormDialog, PageHeader, Section, StatusBadge, selectClass, useFetch } from "@/components/kit";
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { Textarea } from "@/components/ui/textarea";
import { api } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import { COMPLAINT_TRANSITIONS, COMPLAINT_TYPES_CUSTOMER, COMPLAINT_TYPES_WORKER } from "@/lib/constants";
import { dateTime, label } from "@/lib/format";
import { useUserOptions } from "@/lib/lookups";
import { runAction } from "@/components/kit";

type Complaint = { id: string; complaintNumber: string; complainantType: string; complaintType: string; subject: string; description: string; priority: string; status: string; assignedTo?: string; bookingId?: string; resolution?: string; createdAt: string; updatedAt: string };
type History = { id: string; action: string; fromStatus?: string; toStatus?: string; note?: string; actorId?: string; createdAt: string };

function Detail({ c, onClose, staff }: { c: Complaint | null; onClose: () => void; staff: boolean }) {
  const q = useFetch<{ complaint: Complaint; history: History[] }>(c ? `/api/complaints/${c.id}` : null);
  const users = useUserOptions(staff);
  const [note, setNote] = useState("");
  const cur = q.data?.complaint ?? c;
  const reload = () => q.reload();
  return (
    <Dialog open={!!c} onOpenChange={(o) => !o && onClose()}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-2xl">
        {cur && (
          <>
            <DialogHeader>
              <DialogTitle>{cur.complaintNumber} · {cur.subject}</DialogTitle>
              <DialogDescription>{label(cur.complaintType)} · {label(cur.priority)} priority · <StatusBadge value={cur.status} /></DialogDescription>
            </DialogHeader>
            <p className="text-sm whitespace-pre-wrap">{cur.description}</p>
            {cur.resolution && <p className="rounded-lg bg-muted p-3 text-sm"><strong>Resolution:</strong> {cur.resolution}</p>}
            <div className="flex flex-wrap gap-2">
              {staff && (COMPLAINT_TRANSITIONS[cur.status] ?? []).map((to) => (
                <ActionButton key={to} size="sm" variant={to === "REJECTED" ? "destructive" : "outline"} prompt={["RESOLVED", "REJECTED"].includes(to) ? "Resolution / reason" : "Note (optional)"} promptRequired={["RESOLVED", "REJECTED"].includes(to)}
                  run={(n) => api.post(`/api/complaints/${cur.id}/status`, { status: to, note: n || null })} onDone={reload}>{label(to)}</ActionButton>
              ))}
              {!staff && cur.status === "RESOLVED" && (
                <>
                  <ActionButton size="sm" run={() => api.post(`/api/complaints/${cur.id}/status`, { status: "CLOSED" })} onDone={reload}>Accept & close</ActionButton>
                  <ActionButton size="sm" variant="destructive" prompt="What is still wrong?" promptRequired run={(n) => api.post(`/api/complaints/${cur.id}/status`, { status: "IN_PROGRESS", note: n })} onDone={reload}>Reopen</ActionButton>
                </>
              )}
              {staff && !["CLOSED", "REJECTED"].includes(cur.status) && (
                <FormDialog title="Assign complaint" trigger="Assign" triggerVariant="outline" triggerSize="sm"
                  fields={[{ name: "assigneeUserId", label: "Assign to", type: "select", options: users, required: true, raw: true }]}
                  onSubmit={(v) => api.post(`/api/complaints/${cur.id}/assign`, v)} onDone={reload} success="Assigned" />
              )}
            </div>
            <h3 className="font-medium">History</h3>
            <ul className="space-y-2 text-sm">
              {(q.data?.history ?? []).map((h) => (
                <li key={h.id} className="rounded border p-2">
                  <div className="text-xs text-muted-foreground">{dateTime(h.createdAt)} · {label(h.action)} {h.toStatus && `→ ${label(h.toStatus)}`}</div>
                  {h.note && <div className="mt-1 whitespace-pre-wrap">{h.note}</div>}
                </li>
              ))}
            </ul>
            {!["CLOSED"].includes(cur.status) && (
              <div className="flex gap-2">
                <Textarea aria-label="Comment" value={note} onChange={(e) => setNote(e.target.value)} placeholder="Add a comment…" />
                <Button disabled={!note.trim()} onClick={async () => { if (await runAction(() => api.post(`/api/complaints/${cur.id}/comments`, { note }), "Comment added")) { setNote(""); reload(); } }}>Send</Button>
              </div>
            )}
          </>
        )}
      </DialogContent>
    </Dialog>
  );
}

export default function ComplaintsPage() {
  const { hasRole } = useAuth();
  const staff = hasRole("ADMIN", "SUPER_ADMIN");
  const isWorker = hasRole("WORKER");
  const isCustomer = hasRole("CUSTOMER");
  const [scope, setScope] = useState(staff ? "" : "mine");
  const q = useFetch<Complaint[]>(`/api/complaints${scope ? `?scope=${scope}` : ""}`);
  const [sel, setSel] = useState<Complaint | null>(null);
  return (
    <>
      <PageHeader
        title="Complaints"
        description="Every complaint keeps a full history. Staff move it through open → in progress → resolved; the person who raised it can accept or reopen."
        actions={
          (isCustomer || isWorker) && (
            <FormDialog title="Raise a complaint" trigger="New complaint"
              fields={[
                ...(isCustomer && isWorker ? [{ name: "complainantType", label: "Raising as", type: "select" as const, options: ["CUSTOMER", "WORKER"], required: true }] : []),
                { name: "complaintType", label: "Type", type: "select", options: isWorker && !isCustomer ? COMPLAINT_TYPES_WORKER : isCustomer && !isWorker ? COMPLAINT_TYPES_CUSTOMER : [...new Set([...COMPLAINT_TYPES_CUSTOMER, ...COMPLAINT_TYPES_WORKER])], required: true },
                { name: "priority", label: "Priority", type: "select", options: ["LOW", "MEDIUM", "HIGH"], defaultValue: "MEDIUM" },
                { name: "subject", label: "Subject", required: true },
                { name: "description", label: "Details", type: "textarea", required: true },
              ]}
              onSubmit={(v) => api.post("/api/complaints", { complainantType: isWorker && !isCustomer ? "WORKER" : "CUSTOMER", ...v })} onDone={q.reload} success="Complaint submitted" />
          )
        }
      />
      <Section actions={staff && (
        <select className={selectClass} value={scope} onChange={(e) => setScope(e.target.value)} aria-label="Scope">
          <option value="">All complaints</option>
          <option value="assigned">Assigned to me</option>
        </select>
      )}>
        <Async q={q}>
          {(rows) => (
            <DataTable rows={rows} onRowClick={setSel} empty="No complaints."
              columns={[
                { key: "complaintNumber", header: "Number", render: (c) => <span className="font-medium">{c.complaintNumber}</span> },
                { key: "subject", header: "Subject" },
                { key: "complainantType", header: "From", render: (c) => label(c.complainantType) },
                { key: "complaintType", header: "Type", render: (c) => label(c.complaintType) },
                { key: "priority", header: "Priority", render: (c) => <StatusBadge value={c.priority} /> },
                { key: "createdAt", header: "Raised", render: (c) => dateTime(c.createdAt) },
                { key: "status", header: "Status", render: (c) => <StatusBadge value={c.status} /> },
              ]} />
          )}
        </Async>
      </Section>
      <Detail c={sel} staff={staff} onClose={() => { setSel(null); q.reload(); }} />
    </>
  );
}
