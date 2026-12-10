"use client";

import { useState } from "react";
import { Async, DataTable, PageHeader, Section, useFetch } from "@/components/kit";
import { Input } from "@/components/ui/input";
import { Dialog, DialogContent, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import type { Page } from "@/lib/api";
import { dateTime, label } from "@/lib/format";
import { useUserOptions } from "@/lib/lookups";

type Audit = { id: string; userId?: string; action: string; entityType?: string; entityId?: string; oldValues?: string; newValues?: string; ipAddress?: string; userAgent?: string; createdAt: string };

export default function AuditPage() {
  const [entityType, setEntityType] = useState("");
  const [action, setAction] = useState("");
  const [from, setFrom] = useState("");
  const [sel, setSel] = useState<Audit | null>(null);
  const users = useUserOptions();
  const qs = new URLSearchParams({ size: "200" });
  if (entityType) qs.set("entityType", entityType);
  if (action) qs.set("action", action);
  if (from) qs.set("from", from);
  const q = useFetch<Page<Audit>>(`/api/audit-logs?${qs}`);
  const who = (id?: string) => (id ? users.find((u) => u.value === id)?.label.split(" · ")[0] ?? id.slice(0, 8) : "System");

  return (
    <>
      <PageHeader title="Audit log" description="Append-only record of who did what and when. The database rejects edits and deletes to this table." />
      <Section>
        <div className="mb-4 flex flex-wrap gap-2">
          <Input className="w-48" placeholder="Entity type (e.g. Booking)" value={entityType} onChange={(e) => setEntityType(e.target.value)} aria-label="Entity type" />
          <Input className="w-48" placeholder="Action (e.g. LOGIN)" value={action} onChange={(e) => setAction(e.target.value.toUpperCase())} aria-label="Action" />
          <Input className="w-44" type="date" value={from} onChange={(e) => setFrom(e.target.value)} aria-label="From date" />
        </div>
        <Async q={q}>
          {(p) => (
            <DataTable searchable={false} rows={p.content} onRowClick={setSel}
              columns={[
                { key: "createdAt", header: "When", render: (a) => dateTime(a.createdAt) },
                { key: "userId", header: "User", render: (a) => who(a.userId) },
                { key: "action", header: "Action", render: (a) => label(a.action) },
                { key: "entityType", header: "Entity", render: (a) => a.entityType ?? "—" },
                { key: "ipAddress", header: "IP", render: (a) => a.ipAddress ?? "—" },
              ]} />
          )}
        </Async>
      </Section>
      <Dialog open={!!sel} onOpenChange={(o) => !o && setSel(null)}>
        <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-2xl">
          <DialogHeader><DialogTitle>{sel && label(sel.action)}</DialogTitle></DialogHeader>
          {sel && (
            <div className="space-y-3 text-sm">
              <div>{dateTime(sel.createdAt)} · {who(sel.userId)} · {sel.entityType} {sel.entityId}</div>
              {sel.oldValues && <><div className="font-medium">Before</div><pre className="overflow-auto rounded bg-muted p-2 text-xs whitespace-pre-wrap">{sel.oldValues}</pre></>}
              {sel.newValues && <><div className="font-medium">After</div><pre className="overflow-auto rounded bg-muted p-2 text-xs whitespace-pre-wrap">{sel.newValues}</pre></>}
              {sel.userAgent && <div className="text-xs text-muted-foreground">{sel.userAgent}</div>}
            </div>
          )}
        </DialogContent>
      </Dialog>
    </>
  );
}
