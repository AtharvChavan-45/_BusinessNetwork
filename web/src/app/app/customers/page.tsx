"use client";

import { Async, DataTable, FormDialog, PageHeader, Section, useFetch, type FieldDef } from "@/components/kit";
import { api, type Page } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import { dateTime } from "@/lib/format";

type Customer = { id: string; customerCode: string; fullName: string; phone?: string; email?: string; address?: string; village?: string; hasLogin: boolean; createdAt: string };

const fields = (c?: Customer): FieldDef[] => [
  { name: "fullName", label: "Full name", required: true, defaultValue: c?.fullName },
  { name: "phone", label: "Mobile", defaultValue: c?.phone, placeholder: "10-digit Indian mobile" },
  { name: "email", label: "Email", type: "email", defaultValue: c?.email },
  { name: "village", label: "Village", defaultValue: c?.village },
  { name: "address", label: "Address", type: "textarea", defaultValue: c?.address },
];

export default function CustomersPage() {
  const { hasRole } = useAuth();
  const canEdit = hasRole("ADMIN", "SUPER_ADMIN");
  const q = useFetch<Page<Customer>>("/api/customers?size=200");
  return (
    <>
      <PageHeader
        title="Customers"
        description="Walk-in and registered customers. Contact details are visible to staff only."
        actions={canEdit && <FormDialog title="Add walk-in customer" trigger="Add customer" fields={fields()} onSubmit={(v) => api.post("/api/customers", v)} onDone={q.reload} />}
      />
      <Section>
        <Async q={q}>
          {(p) => (
            <DataTable
              rows={p.content}
              columns={[
                { key: "customerCode", header: "Code" },
                { key: "fullName", header: "Name", render: (c) => <span className="font-medium">{c.fullName}</span> },
                { key: "phone", header: "Mobile", render: (c) => c.phone ?? "—" },
                { key: "email", header: "Email", render: (c) => c.email ?? "—" },
                { key: "address", header: "Address", render: (c) => c.address ?? "—" },
                { key: "hasLogin", header: "Online account", render: (c) => (c.hasLogin ? "Yes" : "No") },
                { key: "createdAt", header: "Since", render: (c) => dateTime(c.createdAt) },
              ]}
              actions={canEdit ? (c) => <FormDialog title={`Edit ${c.customerCode}`} trigger="Edit" triggerVariant="outline" triggerSize="xs" fields={fields(c)} onSubmit={(v) => api.put(`/api/customers/${c.id}`, v)} onDone={q.reload} /> : undefined}
            />
          )}
        </Async>
      </Section>
    </>
  );
}
