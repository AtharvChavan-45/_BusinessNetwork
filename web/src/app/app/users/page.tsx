"use client";

import { useState } from "react";
import { ActionButton, Async, DataTable, FormDialog, PageHeader, Section, StatusBadge, selectClass, useFetch } from "@/components/kit";
import { Badge } from "@/components/ui/badge";
import { Dialog, DialogContent, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { api, type Page } from "@/lib/api";
import { ROLE_LABEL, useAuth, type Role } from "@/lib/auth";
import { ROLES, USER_STATUSES } from "@/lib/constants";
import { dateTime, label } from "@/lib/format";

type U = { id: string; fullName: string; email: string; phone?: string; status: string; roles: Role[]; lastLoginAt?: string; createdAt: string };
type LH = { createdAt: string; success: boolean; failureReason?: string; ipAddress?: string; userAgent?: string };

export default function UsersPage() {
  const { hasRole, user: me } = useAuth();
  const isSuper = hasRole("SUPER_ADMIN");
  const [q, setQ] = useState("");
  const [role, setRole] = useState("");
  const params = new URLSearchParams({ size: "200" });
  if (q) params.set("q", q);
  if (role) params.set("role", role);
  const list = useFetch<Page<U>>(`/api/admin/users?${params}`);
  const [hist, setHist] = useState<U | null>(null);
  const history = useFetch<Page<LH>>(hist ? `/api/admin/users/${hist.id}/login-history?size=50` : null);
  // Admins may manage operational roles; only a super admin can grant SUPER_ADMIN or ADMIN.
  const grantable = (ROLES as Role[]).filter((r) => isSuper || !["SUPER_ADMIN", "ADMIN"].includes(r));

  return (
    <>
      <PageHeader
        title="Users & roles"
        description="One person can hold several roles (e.g. shareholder and worker) and switch dashboards. Shareholder and worker records are created from their own screens."
        actions={
          <FormDialog title="Create user" trigger="Add user"
            fields={[
              { name: "fullName", label: "Full name", required: true },
              { name: "email", label: "Email", type: "email", required: true },
              { name: "phone", label: "Mobile" },
              { name: "initialPassword", label: "Initial password", type: "password", help: "Leave blank to email an activation link (needs SMTP). The user should change it after first login." },
              { name: "role", label: "Initial role", type: "select", options: grantable.map((r) => ({ value: r, label: ROLE_LABEL[r] })), required: true },
            ]}
            onSubmit={(v) => { const { role: r, ...rest } = v; return api.post("/api/admin/users", { ...rest, roles: [r] }); }} onDone={list.reload} success="User created" />
        }
      />
      <Section>
        <div className="mb-4 flex flex-wrap gap-2">
          <Input className="w-64" placeholder="Name or email" value={q} onChange={(e) => setQ(e.target.value)} aria-label="Search users" />
          <select className={`${selectClass} w-44`} value={role} onChange={(e) => setRole(e.target.value)} aria-label="Role">
            <option value="">All roles</option>
            {ROLES.map((r) => <option key={r} value={r}>{ROLE_LABEL[r as Role]}</option>)}
          </select>
        </div>
        <Async q={list}>
          {(p) => (
            <DataTable searchable={false} rows={p.content}
              columns={[
                { key: "fullName", header: "Name", render: (u) => <div><div className="font-medium">{u.fullName}</div><div className="text-xs text-muted-foreground">{u.email}</div></div> },
                { key: "roles", header: "Roles", render: (u) => <div className="flex flex-wrap gap-1">{u.roles.map((r) => <Badge key={r} variant="secondary">{ROLE_LABEL[r]}</Badge>)}</div> },
                { key: "status", header: "Status", render: (u) => <StatusBadge value={u.status} /> },
                { key: "lastLoginAt", header: "Last login", render: (u) => dateTime(u.lastLoginAt) },
              ]}
              actions={(u) => u.id === me?.id ? <span className="text-xs text-muted-foreground">You</span> : (
                <>
                  <FormDialog title={`Roles · ${u.fullName}`} trigger="Roles" triggerVariant="outline" triggerSize="xs"
                    description="Granting SHAREHOLDER here only gives access; legal shareholding comes from recorded allotments."
                    fields={grantable.map((r) => ({ name: r, label: ROLE_LABEL[r], type: "checkbox" as const, defaultValue: u.roles.includes(r) }))}
                    onSubmit={async (v) => {
                      for (const r of grantable) {
                        const want = !!v[r], has = u.roles.includes(r);
                        if (want && !has) await api.post(`/api/admin/users/${u.id}/roles/${r}`);
                        if (!want && has) await api.delete(`/api/admin/users/${u.id}/roles/${r}`);
                      }
                    }} onDone={list.reload} success="Roles updated" />
                  <FormDialog title={`Status · ${u.fullName}`} trigger="Status" triggerVariant="outline" triggerSize="xs"
                    fields={[{ name: "status", label: "Status", type: "select", options: USER_STATUSES, defaultValue: u.status, required: true }, { name: "reason", label: "Reason", type: "textarea" }]}
                    onSubmit={(v) => api.put(`/api/admin/users/${u.id}/status`, v)} onDone={list.reload} success="Status updated" />
                  <ActionButton run={async () => setHist(u)}>Logins</ActionButton>
                </>
              )} />
          )}
        </Async>
      </Section>
      <Dialog open={!!hist} onOpenChange={(o) => !o && setHist(null)}>
        <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-3xl">
          <DialogHeader><DialogTitle>Login history · {hist?.fullName}</DialogTitle></DialogHeader>
          <Async q={history}>
            {(p) => (
              <DataTable searchable={false} rows={p.content.map((x, i) => ({ ...x, id: String(i) }))}
                columns={[
                  { key: "createdAt", header: "When", render: (x) => dateTime(x.createdAt) },
                  { key: "success", header: "Result", render: (x) => <StatusBadge value={x.success ? "SUCCESS" : "FAILED"} /> },
                  { key: "failureReason", header: "Reason", render: (x) => label(x.failureReason) },
                  { key: "ipAddress", header: "IP", render: (x) => x.ipAddress ?? "—" },
                ]} />
            )}
          </Async>
        </DialogContent>
      </Dialog>
    </>
  );
}
