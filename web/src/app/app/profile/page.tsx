"use client";

import { ActionButton, Async, DataTable, FormDialog, KeyValues, PageHeader, Section, StatusBadge, useFetch } from "@/components/kit";
import { Badge } from "@/components/ui/badge";
import { api, type Page } from "@/lib/api";
import { ROLE_LABEL, useAuth } from "@/lib/auth";
import { dateTime, label } from "@/lib/format";

type Session = { id: string; issuedAt: string; expiresAt: string; ipAddress?: string; userAgent?: string };
type LH = { createdAt: string; success: boolean; failureReason?: string; ipAddress?: string; userAgent?: string };

export default function ProfilePage() {
  const { user, refreshUser, logout } = useAuth();
  const sessions = useFetch<Session[]>("/api/auth/sessions");
  const history = useFetch<Page<LH>>("/api/auth/login-history?size=20");
  if (!user) return null;
  return (
    <>
      <PageHeader title="Profile & security" actions={
        <>
          <FormDialog title="Edit profile" trigger="Edit profile" triggerVariant="outline"
            fields={[{ name: "fullName", label: "Full name", required: true, defaultValue: user.fullName }, { name: "phone", label: "Mobile", defaultValue: user.phone }]}
            onSubmit={(v) => api.put("/api/auth/me", v)} onDone={refreshUser} />
          <FormDialog title="Change password" description="Other sessions are signed out after a password change." trigger="Change password"
            fields={[{ name: "currentPassword", label: "Current password", type: "password", required: true }, { name: "newPassword", label: "New password", type: "password", required: true, help: "8–72 characters, including letters and numbers." }]}
            onSubmit={(v) => api.post("/api/auth/change-password", v)} success="Password changed" />
        </>
      } />
      <div className="space-y-6">
        <Section>
          <KeyValues cols={3} items={[
            ["Name", user.fullName], ["Email", user.email], ["Mobile", user.phone],
            ["Roles", <div key="r" className="flex flex-wrap gap-1">{user.roles.map((r) => <Badge key={r} variant="secondary">{ROLE_LABEL[r]}</Badge>)}</div>],
            ["Status", <StatusBadge key="s" value={user.status} />], ["Member since", dateTime(user.createdAt)],
          ]} />
        </Section>
        <Section title="Active sessions" description="Each sign-in on a device holds a refresh token. Revoke any you do not recognise." actions={<ActionButton size="sm" variant="destructive" confirm="Sign out on this device?" run={logout}>Sign out</ActionButton>}>
          <Async q={sessions}>
            {(rows) => (
              <DataTable searchable={false} rows={rows}
                columns={[
                  { key: "issuedAt", header: "Signed in", render: (s) => dateTime(s.issuedAt) },
                  { key: "expiresAt", header: "Expires", render: (s) => dateTime(s.expiresAt) },
                  { key: "ipAddress", header: "IP", render: (s) => s.ipAddress ?? "—" },
                  { key: "userAgent", header: "Device", className: "max-w-72 truncate", render: (s) => s.userAgent ?? "—" },
                ]}
                actions={(s) => <ActionButton variant="destructive" confirm="Revoke this session?" run={() => api.delete(`/api/auth/sessions/${s.id}`)} onDone={sessions.reload} success="Session revoked">Revoke</ActionButton>} />
            )}
          </Async>
        </Section>
        <Section title="Recent sign-ins">
          <Async q={history}>
            {(p) => (
              <DataTable searchable={false} rows={p.content.map((x, i) => ({ ...x, id: String(i) }))}
                columns={[
                  { key: "createdAt", header: "When", render: (x) => dateTime(x.createdAt) },
                  { key: "success", header: "Result", render: (x) => <StatusBadge value={x.success ? "SUCCESS" : "FAILED"} /> },
                  { key: "failureReason", header: "Reason", render: (x) => (x.failureReason ? label(x.failureReason) : "") },
                  { key: "ipAddress", header: "IP", render: (x) => x.ipAddress ?? "—" },
                ]} />
            )}
          </Async>
        </Section>
      </div>
    </>
  );
}
