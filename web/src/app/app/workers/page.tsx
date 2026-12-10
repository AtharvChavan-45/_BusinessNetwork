"use client";

import { Async, DataTable, FormDialog, Notice, PageHeader, Section, StatusBadge, useFetch, type FieldDef, type Option } from "@/components/kit";
import { api } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import { EMPLOYMENT_TYPES, SALARY_TYPES } from "@/lib/constants";
import { date, label, money } from "@/lib/format";
import { useBusinessOptions } from "@/lib/lookups";

type Worker = {
  id: string; userId: string; employeeCode: string; name: string; email: string; phone?: string; businessId?: string; designation: string; joiningDate: string;
  employmentType: string; salaryType: string; baseRate: number; commissionPercent?: number; overtimeMultiplier: number; standardDailyHours: number; status: string; alsoShareholder: boolean;
};

function workerFields(biz: Option[], w?: Worker): FieldDef[] {
  return [
    ...(w ? [] : [
      { name: "fullName", label: "Full name", required: true },
      { name: "email", label: "Email (login)", type: "email" as const, required: true },
      { name: "phone", label: "Mobile" },
      { name: "initialPassword", label: "Initial password", type: "password" as const, help: "Leave blank to send an activation link instead (needs SMTP)." },
    ]),
    { name: "businessId", label: "Business", type: "select", options: biz, defaultValue: w?.businessId },
    { name: "designation", label: "Designation", required: true, defaultValue: w?.designation },
    { name: "joiningDate", label: "Joining date", type: "date", required: true, defaultValue: w?.joiningDate },
    { name: "employmentType", label: "Employment type", type: "select", options: EMPLOYMENT_TYPES, required: true, defaultValue: w?.employmentType },
    { name: "salaryType", label: "Salary model", type: "select", options: SALARY_TYPES, required: true, defaultValue: w?.salaryType },
    { name: "baseRate", label: "Base rate (₹ per hour/day/month/trip/event)", type: "number", required: true, defaultValue: w?.baseRate, showIf: (v) => v.salaryType !== "COMMISSION" },
    { name: "commissionPercent", label: "Commission %", type: "number", defaultValue: w?.commissionPercent, required: true, showIf: (v) => v.salaryType === "COMMISSION" },
    { name: "overtimeMultiplier", label: "Overtime multiplier", type: "number", defaultValue: w?.overtimeMultiplier ?? 1.5 },
    { name: "standardDailyHours", label: "Standard daily hours", type: "number", defaultValue: w?.standardDailyHours ?? 8 },
    { name: "bankAccountNumber", label: "Bank account number", help: "Stored encrypted; only the last 4 digits are ever shown." },
    ...(w ? [{ name: "status", label: "Status", type: "select" as const, options: ["ACTIVE", "INACTIVE", "TERMINATED"], defaultValue: w.status }] : []),
  ];
}

export default function WorkersPage() {
  const { hasRole } = useAuth();
  const canEdit = hasRole("ADMIN", "SUPER_ADMIN");
  const q = useFetch<Worker[]>("/api/workers");
  const biz = useBusinessOptions();
  const bizName = (id?: string) => biz.find((b) => b.value === id)?.label ?? "—";
  return (
    <>
      <PageHeader
        title="Workers"
        description="Employees and casual workers with one of six salary models. A worker can also be a shareholder; they still cannot approve their own pay."
        actions={canEdit && <FormDialog title="Onboard worker" trigger="Add worker" fields={workerFields(biz)} onSubmit={(v) => api.post("/api/workers", v)} onDone={q.reload} />}
      />
      <Section>
        <Async q={q}>
          {(rows) => (
            <DataTable
              rows={rows}
              columns={[
                { key: "employeeCode", header: "Code" },
                { key: "name", header: "Name", render: (w) => <span className="font-medium">{w.name}{w.alsoShareholder && <span className="ml-1 text-xs text-muted-foreground">(shareholder)</span>}</span> },
                { key: "designation", header: "Designation" },
                { key: "businessId", header: "Business", render: (w) => bizName(w.businessId) },
                { key: "salaryType", header: "Pay model", render: (w) => label(w.salaryType) },
                { key: "baseRate", header: "Rate", align: "right", render: (w) => (w.salaryType === "COMMISSION" ? `${w.commissionPercent}%` : money(w.baseRate)) },
                { key: "joiningDate", header: "Joined", render: (w) => date(w.joiningDate) },
                { key: "status", header: "Status", render: (w) => <StatusBadge value={w.status} /> },
              ]}
              actions={canEdit ? (w) => <FormDialog title={`Edit ${w.employeeCode}`} trigger="Edit" triggerVariant="outline" triggerSize="xs" fields={workerFields(biz, w)} onSubmit={(v) => api.put(`/api/workers/${w.id}`, v)} onDone={q.reload} /> : undefined}
            />
          )}
        </Async>
        {!canEdit && <div className="mt-4"><Notice>Read-only view. Only admins can onboard or edit workers.</Notice></div>}
      </Section>
    </>
  );
}
