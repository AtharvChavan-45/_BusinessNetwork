"use client";

import { DataTable } from "@/components/kit";
import { money } from "@/lib/format";

export type JournalLine = { accountCode: string; accountName: string; businessName?: string; entryType: string; debit: number; credit: number; description?: string };
export type Journal = {
  id: string; entryNumber: string; entryDate: string; description: string; totalDebit: number; totalCredit: number; sourceType?: string; sourceId?: string;
  transactionId?: string; reversed: boolean; createdBy: string; createdAt: string; lines: JournalLine[];
};

export function JournalLines({ lines }: { lines: JournalLine[] }) {
  const dr = lines.reduce((s, l) => s + Number(l.debit), 0);
  const cr = lines.reduce((s, l) => s + Number(l.credit), 0);
  return (
    <DataTable
      searchable={false}
      rows={[...lines.map((l, i) => ({ ...l, id: String(i) })), { id: "total", accountCode: "", accountName: "Total", entryType: "", debit: dr, credit: cr } as JournalLine & { id: string }]}
      columns={[
        { key: "accountCode", header: "Account", render: (l) => (l.accountCode ? `${l.accountCode} · ${l.accountName}` : <strong>{l.accountName}</strong>) },
        { key: "businessName", header: "Business", render: (l) => l.businessName ?? "" },
        { key: "description", header: "Memo", render: (l) => l.description ?? "" },
        { key: "debit", header: "Debit", align: "right", render: (l) => (Number(l.debit) ? money(l.debit) : "") },
        { key: "credit", header: "Credit", align: "right", render: (l) => (Number(l.credit) ? money(l.credit) : "") },
      ]}
    />
  );
}
