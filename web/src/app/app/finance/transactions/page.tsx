"use client";

import { useEffect, useState } from "react";
import { ActionButton, Async, DataTable, KeyValues, PageHeader, Section, StatusBadge, selectClass, useFetch } from "@/components/kit";
import { JournalLines, type Journal } from "@/components/journal-lines";
import { Dialog, DialogContent, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Button } from "@/components/ui/button";
import { api, type Page } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import { PAYMENT_METHODS } from "@/lib/constants";
import { dateTime, label, money } from "@/lib/format";
import { useBusinessOptions } from "@/lib/lookups";

type Txn = {
  id: string; transactionNumber: string; transactionType: string; direction: string; amount: number; transactionDate: string; businessId?: string; businessName?: string;
  accountName?: string; paymentMethod?: string; referenceNumber?: string; category?: string; description?: string; createdBy?: string; reversed: boolean;
  journalEntryNumber?: string; journalEntryId?: string; sourceType?: string; verifiedBy?: string; verifiedAt?: string; approvalStatus?: string;
};

function TxnDetail({ t, onClose }: { t: Txn | null; onClose: () => void }) {
  const j = useFetch<Journal>(t?.journalEntryId ? `/api/finance/journal-entries/${t.journalEntryId}` : null);
  return (
    <Dialog open={!!t} onOpenChange={(o) => !o && onClose()}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-3xl">
        {t && (
          <>
            <DialogHeader><DialogTitle>{t.transactionNumber}</DialogTitle></DialogHeader>
            <KeyValues cols={3} items={[
              ["Type", label(t.transactionType)], ["Direction", t.direction], ["Amount", money(t.amount)],
              ["Date", dateTime(t.transactionDate)], ["Business", t.businessName], ["Account", t.accountName],
              ["Method", label(t.paymentMethod)], ["Reference", t.referenceNumber], ["Created by", t.createdBy],
              ["Source", t.sourceType], ["Verified", t.verifiedAt ? dateTime(t.verifiedAt) : "Not yet"], ["Description", t.description],
            ]} />
            <h3 className="mt-2 font-medium">Journal entry {t.journalEntryNumber}</h3>
            <Async q={j}>{(x) => <JournalLines lines={x.lines} />}</Async>
          </>
        )}
      </DialogContent>
    </Dialog>
  );
}

export default function TransactionsPage() {
  const { hasRole } = useAuth();
  const biz = useBusinessOptions();
  const [f, setF] = useState({ from: "", to: "", businessId: "", direction: "", paymentMethod: "", q: "" });
  const [qText, setQText] = useState("");
  const [sel, setSel] = useState<Txn | null>(null);
  useEffect(() => {
    const t = setTimeout(() => setF((s) => ({ ...s, q: qText })), 350);
    return () => clearTimeout(t);
  }, [qText]);
  const params = new URLSearchParams({ size: "200" });
  Object.entries(f).forEach(([k, v]) => v && params.set(k, v));
  const q = useFetch<Page<Txn>>(`/api/finance/transactions?${params}`);
  const set = (k: keyof typeof f, v: string) => setF((s) => ({ ...s, [k]: v }));

  return (
    <>
      <PageHeader title="Transactions" description="Every money movement, each backed by a balanced, immutable journal entry. Corrections are made by reversal, never by editing." />
      <Section>
        <div className="mb-4 flex flex-wrap items-end gap-2">
          <Input className="w-48" placeholder="Search…" value={qText} onChange={(e) => setQText(e.target.value)} aria-label="Search" />
          <Input className="w-40" type="date" value={f.from} onChange={(e) => set("from", e.target.value)} aria-label="From" />
          <Input className="w-40" type="date" value={f.to} onChange={(e) => set("to", e.target.value)} aria-label="To" />
          <select className={`${selectClass} w-56`} value={f.businessId} onChange={(e) => set("businessId", e.target.value)} aria-label="Business">
            <option value="">All businesses</option>
            {biz.map((b) => <option key={b.value} value={b.value}>{b.label}</option>)}
          </select>
          <select className={`${selectClass} w-32`} value={f.direction} onChange={(e) => set("direction", e.target.value)} aria-label="Direction">
            <option value="">In & out</option><option value="IN">In</option><option value="OUT">Out</option>
          </select>
          <select className={`${selectClass} w-40`} value={f.paymentMethod} onChange={(e) => set("paymentMethod", e.target.value)} aria-label="Method">
            <option value="">All methods</option>
            {[...PAYMENT_METHODS, "GATEWAY", "CARD", "NON_CASH"].map((m) => <option key={m} value={m}>{label(m)}</option>)}
          </select>
          <Button variant="ghost" size="sm" onClick={() => { setQText(""); setF({ from: "", to: "", businessId: "", direction: "", paymentMethod: "", q: "" }); }}>Reset</Button>
        </div>
        <Async q={q}>
          {(p) => (
            <DataTable
              searchable={false}
              rows={p.content}
              onRowClick={setSel}
              columns={[
                { key: "transactionNumber", header: "Number", render: (t) => <span className="font-medium">{t.transactionNumber}</span> },
                { key: "transactionDate", header: "Date", render: (t) => dateTime(t.transactionDate) },
                { key: "transactionType", header: "Type", render: (t) => label(t.transactionType) },
                { key: "businessName", header: "Business", render: (t) => t.businessName ?? "—" },
                { key: "description", header: "Description", className: "max-w-64 truncate", render: (t) => t.description ?? "" },
                { key: "amount", header: "Amount", align: "right", render: (t) => <span className={t.direction === "OUT" ? "text-red-600 dark:text-red-400" : "text-emerald-700 dark:text-emerald-400"}>{t.direction === "OUT" ? "−" : "+"}{money(t.amount)}</span> },
                { key: "flags", header: "", render: (t) => <>{t.reversed && <StatusBadge value="REVERSED" />} {t.verifiedAt && <StatusBadge value="VERIFIED" />}</> },
              ]}
              actions={hasRole("ACCOUNTANT", "SUPER_ADMIN") ? (t) => (!t.verifiedAt ? <ActionButton run={() => api.post(`/api/finance/transactions/${t.id}/verify`)} onDone={q.reload} success="Verified">Verify</ActionButton> : null) : undefined}
            />
          )}
        </Async>
      </Section>
      <TxnDetail t={sel} onClose={() => setSel(null)} />
    </>
  );
}
