"use client";

import Link from "next/link";
import { useState } from "react";
import { ActionButton, Async, DataTable, FormDialog, PageHeader, Section, StatusBadge, selectClass, useFetch } from "@/components/kit";
import { api, type Page } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import { EXPENSE_CATEGORIES, PAYMENT_METHODS } from "@/lib/constants";
import { date, label, money, todayIST } from "@/lib/format";
import { useBusinessOptions, useDocumentOptions } from "@/lib/lookups";

type Expense = {
  id: string; expenseNumber: string; businessId?: string; businessName?: string; expenseCategory: string; description: string; vendorName?: string; amount: number; approvedAmount?: number;
  approvalMode: string; approvalId?: string; status: string; rejectionReason?: string; expenseDate: string; requestedBy: string; requestedById: string; decidedBy?: string;
};

export default function ExpensesPage() {
  const { user, hasRole } = useAuth();
  const canAct = hasRole("ACCOUNTANT", "ADMIN", "SUPER_ADMIN");
  const [status, setStatus] = useState("");
  const q = useFetch<Page<Expense>>(`/api/finance/expenses?size=200${status ? `&status=${status}` : ""}`);
  const biz = useBusinessOptions();
  const quotes = useDocumentOptions("QUOTATION", canAct);
  return (
    <>
      <PageHeader
        title="Expenses"
        description="Expenses within the delegated limit are decided by a staff member other than the requester; larger ones go to a shareholder vote automatically."
        actions={
          canAct && (
            <FormDialog title="Request expense" trigger="New expense"
              fields={[
                { name: "businessId", label: "Business", type: "select", options: biz },
                { name: "expenseCategory", label: "Category", type: "select", options: EXPENSE_CATEGORIES, required: true },
                { name: "description", label: "Description", type: "textarea", required: true },
                { name: "vendorName", label: "Vendor" },
                { name: "amount", label: "Amount (₹)", type: "number", required: true },
                { name: "expenseDate", label: "Date", type: "date", defaultValue: todayIST() },
                { name: "quotationDocumentId", label: "Quotation document", type: "select", options: quotes, raw: true },
              ]}
              onSubmit={(v) => api.post("/api/finance/expenses", v)} onDone={q.reload} success="Expense requested" />
          )
        }
      />
      <Section actions={
        <select className={selectClass} value={status} onChange={(e) => setStatus(e.target.value)} aria-label="Status">
          <option value="">All statuses</option>
          {["PENDING_APPROVAL", "APPROVED", "REJECTED", "PAID", "CANCELLED"].map((s) => <option key={s} value={s}>{label(s)}</option>)}
        </select>
      }>
        <Async q={q}>
          {(p) => (
            <DataTable
              rows={p.content}
              columns={[
                { key: "expenseNumber", header: "Number" },
                { key: "expenseDate", header: "Date", render: (e) => date(e.expenseDate) },
                { key: "businessName", header: "Business", render: (e) => e.businessName ?? "Company" },
                { key: "expenseCategory", header: "Category", render: (e) => label(e.expenseCategory) },
                { key: "description", header: "Description", className: "max-w-64 truncate" },
                { key: "amount", header: "Amount", align: "right", render: (e) => money(e.approvedAmount ?? e.amount) },
                { key: "approvalMode", header: "Route", render: (e) => (e.approvalId ? <Link className="underline" href={`/app/approvals/${e.approvalId}`}>Shareholder vote</Link> : label(e.approvalMode)) },
                { key: "requestedBy", header: "Requested by" },
                { key: "status", header: "Status", render: (e) => <StatusBadge value={e.status} /> },
              ]}
              actions={(e) =>
                canAct ? (
                  <>
                    {e.status === "PENDING_APPROVAL" && !e.approvalId && e.requestedById !== user?.id && (
                      <>
                        <FormDialog title={`Approve ${e.expenseNumber}`} trigger="Approve" triggerSize="xs"
                          fields={[{ name: "approvedAmount", label: "Approved amount (₹)", type: "number", defaultValue: e.amount }]}
                          onSubmit={(v) => api.post(`/api/finance/expenses/${e.id}/decide`, { approve: true, approvedAmount: v.approvedAmount })} onDone={q.reload} success="Approved" />
                        <ActionButton variant="destructive" prompt="Reason" promptRequired run={(reason) => api.post(`/api/finance/expenses/${e.id}/decide`, { approve: false, reason })} onDone={q.reload}>Reject</ActionButton>
                      </>
                    )}
                    {e.status === "APPROVED" && (
                      <FormDialog title={`Pay ${e.expenseNumber}`} trigger="Pay" triggerSize="xs"
                        fields={[{ name: "paymentMethod", label: "Method", type: "select", options: PAYMENT_METHODS, required: true }, { name: "reference", label: "Reference" }]}
                        onSubmit={(v) => api.post(`/api/finance/expenses/${e.id}/pay`, v)} onDone={q.reload} success="Expense paid" />
                    )}
                    {["PENDING_APPROVAL", "APPROVED"].includes(e.status) && e.requestedById === user?.id && (
                      <ActionButton variant="destructive" confirm="Cancel this expense request?" run={() => api.post(`/api/finance/expenses/${e.id}/cancel`)} onDone={q.reload}>Cancel</ActionButton>
                    )}
                  </>
                ) : null
              }
            />
          )}
        </Async>
      </Section>
    </>
  );
}
