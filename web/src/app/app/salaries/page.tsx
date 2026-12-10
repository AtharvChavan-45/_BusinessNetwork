"use client";

import { useState } from "react";
import { ActionButton, Async, DataTable, ErrorBox, FormDialog, KeyValues, Notice, PageHeader, Section, StatusBadge, useFetch } from "@/components/kit";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { api, errorMessage } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import { PAYMENT_METHODS } from "@/lib/constants";
import { date, label, money, number, todayIST } from "@/lib/format";
import { useWorkerOptions } from "@/lib/lookups";
import { selectClass } from "@/components/kit";
import { toast } from "sonner";

type Salary = {
  id: string; workerId: string; workerName: string; employeeCode: string; periodStart: string; periodEnd: string; salaryType: string; units: number;
  basicAmount: number; overtimeAmount: number; bonus: number; deduction: number; totalSalary: number; paymentStatus: string;
  components: { id: string; componentType: string; name: string; amount: number }[];
};
type Calc = { units: number; basic: number; overtime: number; earnings: { name: string; amount: number }[]; deductions: { name: string; amount: number }[]; explanation: string };

function CalculateDialog({ onDone }: { onDone: () => void }) {
  const workers = useWorkerOptions();
  const [open, setOpen] = useState(false);
  const firstOfMonth = todayIST().slice(0, 8) + "01";
  const [f, setF] = useState({ workerId: "", from: firstOfMonth, to: todayIST(), bonusName: "", bonus: "", dedName: "", ded: "" });
  const [preview, setPreview] = useState<Calc | null>(null);
  const [err, setErr] = useState<string | null>(null);
  const set = (k: keyof typeof f, v: string) => setF((s) => ({ ...s, [k]: v }));

  const doPreview = async () => {
    setErr(null);
    try {
      const { data } = await api.get<Calc>("/api/salaries/preview", { params: { workerId: f.workerId, from: f.from, to: f.to } });
      setPreview(data);
    } catch (e) {
      setPreview(null);
      setErr(errorMessage(e));
    }
  };
  const save = async () => {
    setErr(null);
    try {
      await api.post("/api/salaries", {
        workerId: f.workerId, periodStart: f.from, periodEnd: f.to,
        bonuses: f.bonus ? [{ name: f.bonusName || "Bonus", amount: Number(f.bonus) }] : [],
        deductions: f.ded ? [{ name: f.dedName || "Deduction", amount: Number(f.ded) }] : [],
      });
      toast.success("Salary draft created");
      setOpen(false);
      onDone();
    } catch (e) {
      setErr(errorMessage(e));
    }
  };

  return (
    <>
      <Button onClick={() => { setOpen(true); setPreview(null); setErr(null); }}>Calculate salary</Button>
      <Dialog open={open} onOpenChange={setOpen}>
        <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-lg">
          <DialogHeader><DialogTitle>Calculate salary</DialogTitle></DialogHeader>
          <div className="space-y-3">
            <div className="space-y-1.5">
              <Label htmlFor="sw">Worker</Label>
              <select id="sw" className={selectClass} value={f.workerId} onChange={(e) => set("workerId", e.target.value)}>
                <option value="">Select…</option>
                {workers.map((w) => <option key={w.value} value={w.value}>{w.label}</option>)}
              </select>
            </div>
            <div className="grid grid-cols-2 gap-3">
              <div className="space-y-1.5"><Label htmlFor="sf">From</Label><Input id="sf" type="date" value={f.from} onChange={(e) => set("from", e.target.value)} /></div>
              <div className="space-y-1.5"><Label htmlFor="st">To</Label><Input id="st" type="date" value={f.to} onChange={(e) => set("to", e.target.value)} /></div>
              <div className="space-y-1.5"><Label htmlFor="bn">Bonus name</Label><Input id="bn" value={f.bonusName} onChange={(e) => set("bonusName", e.target.value)} /></div>
              <div className="space-y-1.5"><Label htmlFor="ba">Bonus (₹)</Label><Input id="ba" type="number" value={f.bonus} onChange={(e) => set("bonus", e.target.value)} /></div>
              <div className="space-y-1.5"><Label htmlFor="dn">Deduction name</Label><Input id="dn" value={f.dedName} onChange={(e) => set("dedName", e.target.value)} /></div>
              <div className="space-y-1.5"><Label htmlFor="da">Deduction (₹)</Label><Input id="da" type="number" value={f.ded} onChange={(e) => set("ded", e.target.value)} /></div>
            </div>
            <Button variant="outline" disabled={!f.workerId} onClick={doPreview}>Preview from verified records</Button>
            {preview && (
              <div className="rounded-lg border p-3 text-sm">
                <KeyValues items={[["Units", number(preview.units)], ["Basic", money(preview.basic)], ["Overtime", money(preview.overtime)]]} cols={3} />
                <p className="mt-2 text-xs text-muted-foreground">{preview.explanation}</p>
              </div>
            )}
            {err && <ErrorBox message={err} />}
          </div>
          <DialogFooter>
            <Button variant="outline" onClick={() => setOpen(false)}>Close</Button>
            <Button disabled={!f.workerId} onClick={save}>Create draft</Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </>
  );
}

export default function SalariesPage() {
  const { hasRole } = useAuth();
  const q = useFetch<Salary[]>("/api/salaries");
  const canPay = hasRole("ACCOUNTANT", "ADMIN", "SUPER_ADMIN");
  return (
    <>
      <PageHeader
        title="Salaries"
        description="Draft → approved → paid. Calculated only from verified attendance and work. The system refuses approval or payment by the worker themselves."
        actions={canPay && <CalculateDialog onDone={q.reload} />}
      />
      <Notice>Approving and paying are separate steps so that two people are involved. Payment posts a balanced journal entry (Dr salary expense, Cr cash/bank).</Notice>
      <div className="mt-4">
        <Section>
          <Async q={q}>
            {(rows) => (
              <DataTable
                rows={rows}
                columns={[
                  { key: "workerName", header: "Worker", render: (s) => `${s.employeeCode} · ${s.workerName}` },
                  { key: "period", header: "Period", render: (s) => `${date(s.periodStart)} – ${date(s.periodEnd)}` },
                  { key: "salaryType", header: "Model", render: (s) => label(s.salaryType) },
                  { key: "units", header: "Units", align: "right", render: (s) => number(s.units) },
                  { key: "breakdown", header: "Basic + OT + bonus − ded.", render: (s) => <span className="text-xs">{money(s.basicAmount)} + {money(s.overtimeAmount)} + {money(s.bonus)} − {money(s.deduction)}</span> },
                  { key: "totalSalary", header: "Total", align: "right", render: (s) => <strong>{money(s.totalSalary)}</strong> },
                  { key: "paymentStatus", header: "Status", render: (s) => <StatusBadge value={s.paymentStatus} /> },
                ]}
                actions={(s) =>
                  canPay ? (
                    <>
                      {s.paymentStatus === "DRAFT" && <ActionButton variant="default" confirm={`Approve ${money(s.totalSalary)} for ${s.workerName}?`} run={() => api.post(`/api/salaries/${s.id}/approve`)} onDone={q.reload} success="Salary approved">Approve</ActionButton>}
                      {s.paymentStatus === "APPROVED" && (
                        <FormDialog title={`Pay ${s.workerName}`} trigger="Pay" triggerSize="xs"
                          fields={[{ name: "paymentMethod", label: "Method", type: "select", options: PAYMENT_METHODS, required: true }, { name: "reference", label: "Reference" }]}
                          onSubmit={(v) => api.post(`/api/salaries/${s.id}/pay`, v)} onDone={q.reload} success="Salary paid" />
                      )}
                      {["DRAFT", "APPROVED"].includes(s.paymentStatus) && <ActionButton variant="destructive" confirm="Cancel this salary record?" run={() => api.post(`/api/salaries/${s.id}/cancel`)} onDone={q.reload}>Cancel</ActionButton>}
                    </>
                  ) : null
                }
              />
            )}
          </Async>
        </Section>
      </div>
    </>
  );
}
