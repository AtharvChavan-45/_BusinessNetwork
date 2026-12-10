"use client";

import { Async, DataTable, FormDialog, PageHeader, Section, useFetch } from "@/components/kit";
import { api } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import { dateTime, label, money, pct } from "@/lib/format";

type Setting = { setting_key: string; setting_value: string; description?: string; updated_at?: string };
type Policy = { decisionType: string; requiredPercentage: number; delegatedLimit?: number; votingPeriodDays: number; requiresBoardResolution: boolean; requiresShareholderResolution: boolean; statutoryNote?: string; description?: string };

export default function SettingsPage() {
  const { hasRole } = useAuth();
  const canEdit = hasRole("SUPER_ADMIN");
  const settings = useFetch<Setting[]>("/api/closing/settings");
  const policies = useFetch<Policy[]>("/api/approvals/policies");
  return (
    <>
      <PageHeader title="System settings" description="Approval thresholds and accounting parameters. Changes are audited. Confirm tax figures with your chartered accountant." />
      <div className="space-y-6">
        <Section title="Approval policies" description="Weighted shareholder approval needed per decision type. Amounts up to the delegated limit can be approved by staff without a vote.">
          <Async q={policies}>
            {(rows) => (
              <DataTable searchable={false} rows={rows.map((r) => ({ ...r, id: r.decisionType }))}
                columns={[
                  { key: "decisionType", header: "Decision", render: (p) => <div><div className="font-medium">{label(p.decisionType)}</div><div className="text-xs text-muted-foreground">{p.description}</div></div> },
                  { key: "requiredPercentage", header: "Required", align: "right", render: (p) => pct(p.requiredPercentage) },
                  { key: "delegatedLimit", header: "Delegated limit", align: "right", render: (p) => money(p.delegatedLimit) },
                  { key: "votingPeriodDays", header: "Voting days", align: "right" },
                  { key: "requiresBoardResolution", header: "Board resolution", render: (p) => (p.requiresBoardResolution ? "Required" : "—") },
                ]}
                actions={canEdit ? (p) => (
                  <FormDialog title={`Policy · ${label(p.decisionType)}`} trigger="Edit" triggerVariant="outline" triggerSize="xs"
                    fields={[
                      { name: "requiredPercentage", label: "Required approval %", type: "number", required: true, defaultValue: p.requiredPercentage, help: "Share of total voting power that must approve (default 80%)." },
                      { name: "delegatedLimit", label: "Delegated limit (₹)", type: "number", defaultValue: p.delegatedLimit ?? "" },
                      { name: "votingPeriodDays", label: "Voting period (days)", type: "number", defaultValue: p.votingPeriodDays },
                    ]}
                    onSubmit={(v) => api.put(`/api/approvals/policies/${p.decisionType}`, v)} onDone={policies.reload} />
                ) : undefined} />
            )}
          </Async>
        </Section>
        <Section title="Parameters">
          <Async q={settings}>
            {(rows) => (
              <DataTable searchable={false} rows={rows.map((r) => ({ ...r, id: r.setting_key }))}
                columns={[
                  { key: "setting_key", header: "Setting", render: (s) => <div><code className="text-xs">{s.setting_key}</code><div className="text-xs text-muted-foreground">{s.description}</div></div> },
                  { key: "setting_value", header: "Value", align: "right", render: (s) => <strong>{s.setting_value}</strong> },
                  { key: "updated_at", header: "Updated", render: (s) => dateTime(s.updated_at) },
                ]}
                actions={canEdit ? (s) => (
                  <FormDialog title={s.setting_key} description={s.description} trigger="Edit" triggerVariant="outline" triggerSize="xs"
                    fields={[{ name: "value", label: "Value", type: "number", required: true, defaultValue: s.setting_value, raw: true }]}
                    onSubmit={(v) => api.put(`/api/closing/settings/${s.setting_key}`, { value: String(v.value) })} onDone={settings.reload} />
                ) : undefined} />
            )}
          </Async>
        </Section>
      </div>
    </>
  );
}
