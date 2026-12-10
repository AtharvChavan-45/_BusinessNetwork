"use client";

import { useCallback, useEffect, useMemo, useState, type ReactNode } from "react";
import { toast } from "sonner";
import { AlertCircle, ChevronLeft, ChevronRight, Loader2, Search } from "lucide-react";
import { cn } from "@/lib/utils";
import { api, errorMessage } from "@/lib/api";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";
import { Card, CardContent, CardHeader, CardTitle, CardDescription } from "@/components/ui/card";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Skeleton } from "@/components/ui/skeleton";
import { istLocalToInstant, label as humanize } from "@/lib/format";
import { currentLang, translate, useT } from "@/lib/i18n";

/** Translates plain strings; leaves JSX untouched. */
const tr = (t: (s: string) => string, n: ReactNode) => (typeof n === "string" ? t(n) : n);

/* ------------------------------------------------------------------ data */

export function useFetch<T>(path: string | null) {
  const [data, setData] = useState<T | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [tick, setTick] = useState(0);
  // The request key that last finished; "loading" is derived instead of set inside the effect.
  const [done, setDone] = useState<string | null>(null);
  const key = path ? `${path}#${tick}` : null;

  useEffect(() => {
    if (!path || !key) return;
    let live = true;
    api
      .get<T>(path)
      .then((r) => {
        if (!live) return;
        setData(r.data);
        setError(null);
      })
      .catch((e) => live && setError(errorMessage(e)))
      .finally(() => live && setDone(key));
    return () => {
      live = false;
    };
  }, [path, key]);

  const reload = useCallback(() => setTick((t) => t + 1), []);
  return { data, error, loading: key !== null && done !== key, reload, setData };
}

/** Runs an API mutation with toast feedback. Returns true on success. */
export async function runAction(fn: () => Promise<unknown>, success = "Done") {
  try {
    await fn();
    toast.success(translate(currentLang(), success));
    return true;
  } catch (e) {
    toast.error(errorMessage(e));
    return false;
  }
}

/* ---------------------------------------------------------------- layout */

export function PageHeader({ title, description, actions }: { title: string; description?: ReactNode; actions?: ReactNode }) {
  const { t } = useT();
  return (
    <div className="mb-6 flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
      <div>
        <h1 className="text-3xl font-semibold tracking-tight">{t(title)}</h1>
        {description && <p className="mt-1 max-w-3xl text-sm text-muted-foreground">{tr(t, description)}</p>}
      </div>
      {actions && <div className="flex flex-wrap gap-2">{actions}</div>}
    </div>
  );
}

export function Section({ title, description, actions, children, className }: {
  title?: string; description?: ReactNode; actions?: ReactNode; children: ReactNode; className?: string;
}) {
  const { t } = useT();
  return (
    <Card className={className}>
      {(title || actions) && (
        <CardHeader className="flex flex-row items-start justify-between gap-2">
          <div>
            {title && <CardTitle>{t(title)}</CardTitle>}
            {description && <CardDescription className="mt-1">{tr(t, description)}</CardDescription>}
          </div>
          {actions && <div className="flex flex-wrap gap-2">{actions}</div>}
        </CardHeader>
      )}
      <CardContent>{children}</CardContent>
    </Card>
  );
}

export function Stat({ label, value, hint, tone }: { label: string; value: ReactNode; hint?: ReactNode; tone?: "good" | "bad" | "warn" }) {
  const { t } = useT();
  return (
    <Card size="sm">
      <CardContent>
        <div className="text-xs font-medium uppercase tracking-wide text-muted-foreground">{t(label)}</div>
        <div
          className={cn(
            "mt-1 text-2xl font-semibold tabular-nums",
            tone === "good" && "text-emerald-600 dark:text-emerald-400",
            tone === "bad" && "text-red-600 dark:text-red-400",
            tone === "warn" && "text-amber-600 dark:text-amber-400",
          )}
        >
          {value}
        </div>
        {hint && <div className="mt-1 text-xs text-muted-foreground">{tr(t, hint)}</div>}
      </CardContent>
    </Card>
  );
}

export function Loading({ rows = 4 }: { rows?: number }) {
  return (
    <div className="space-y-2">
      {Array.from({ length: rows }).map((_, i) => (
        <Skeleton key={i} className="h-8 w-full" />
      ))}
    </div>
  );
}

export function ErrorBox({ message, onRetry }: { message: string; onRetry?: () => void }) {
  const { t } = useT();
  return (
    <div className="flex items-start gap-3 rounded-lg border border-destructive/30 bg-destructive/5 p-4 text-sm text-destructive">
      <AlertCircle className="mt-0.5 size-4 shrink-0" />
      <div className="flex-1">{t(message)}</div>
      {onRetry && (
        <Button size="sm" variant="outline" onClick={onRetry}>
          {t("Retry")}
        </Button>
      )}
    </div>
  );
}

export function Notice({ children, tone = "info" }: { children: ReactNode; tone?: "info" | "warn" }) {
  return (
    <div
      className={cn(
        "rounded-lg border p-3 text-sm",
        tone === "info" && "border-sky-500/30 bg-sky-500/5 text-sky-800 dark:text-sky-300",
        tone === "warn" && "border-amber-500/40 bg-amber-500/10 text-amber-900 dark:text-amber-300",
      )}
    >
      {children}
    </div>
  );
}

/** Renders loading / error / content for a useFetch result. */
export function Async<T>({ q, children, rows }: { q: { data: T | null; error: string | null; loading: boolean; reload: () => void }; children: (d: T) => ReactNode; rows?: number }) {
  if (q.error) return <ErrorBox message={q.error} onRetry={q.reload} />;
  if (q.loading && q.data === null) return <Loading rows={rows} />;
  if (q.data === null) return null;
  return <>{children(q.data)}</>;
}

export function KeyValues({ items, cols = 2 }: { items: [string, ReactNode][]; cols?: 1 | 2 | 3 }) {
  const { t } = useT();
  return (
    <dl className={cn("grid gap-x-6 gap-y-3 text-sm", cols === 2 && "sm:grid-cols-2", cols === 3 && "sm:grid-cols-3")}>
      {items.map(([k, v]) => (
        <div key={k}>
          <dt className="text-xs text-muted-foreground">{t(k)}</dt>
          <dd className="mt-0.5 font-medium break-words">{v ?? "—"}</dd>
        </div>
      ))}
    </dl>
  );
}

/* ---------------------------------------------------------------- status */

const GOOD = ["ACTIVE", "APPROVED", "PAID", "COMPLETED", "CONFIRMED", "PROCESSED", "VERIFIED", "RESOLVED", "PRESENT", "RECORDED", "ALLOTTED", "ESTABLISHED", "GREEN", "SUCCESS", "AVAILABLE", "DECLARED", "INTACT", "SIGNED", "ACCEPTED", "MATCHED", "BALANCED", "EXECUTED", "CURRENT", "SENT"];
const WARN = ["PENDING", "DRAFT", "SUBMITTED", "IN_PROGRESS", "ASSIGNED", "OPEN", "QUOTE", "PARTIALLY", "SCHEDULED", "VOTING", "YELLOW", "HALF_DAY", "MAINTENANCE", "UNVERIFIED", "WORK_SUBMITTED", "MEDIUM", "CREATED", "INCORPORATION", "BOOKED", "RESERVED", "UNMATCHED", "PROPOSED", "REQUESTED", "UNDER_REVIEW", "PENDING_SIGNATURES"];
const BAD = ["REJECTED", "CANCELLED", "FAILED", "OVERDUE", "MISMATCH", "ABSENT", "RED", "SUSPENDED", "LOCKED", "HIGH", "EXPIRED", "WITHDRAWN", "DISABLED", "REFUNDED"];

export function StatusBadge({ value }: { value?: string | null }) {
  const { t } = useT();
  if (!value) return <span className="text-muted-foreground">—</span>;
  const v = value.toUpperCase();
  const tone = GOOD.some((s) => v.startsWith(s))
    ? "bg-emerald-500/12 text-emerald-700 dark:text-emerald-300 border-emerald-500/30"
    : BAD.some((s) => v.startsWith(s))
      ? "bg-red-500/10 text-red-700 dark:text-red-300 border-red-500/30"
      : WARN.some((s) => v.includes(s))
        ? "bg-amber-500/12 text-amber-800 dark:text-amber-300 border-amber-500/30"
        : "bg-muted text-muted-foreground border-border";
  return (
    <Badge variant="outline" className={cn("font-medium", tone)}>
      {t(humanize(value))}
    </Badge>
  );
}

/* ----------------------------------------------------------------- table */

export type Column<T> = { key: string; header: string; render?: (row: T) => ReactNode; className?: string; align?: "right" };

export function DataTable<T extends object>({
  rows,
  columns,
  actions,
  searchable = true,
  pageSize = 15,
  empty = "Nothing here yet.",
  onRowClick,
}: {
  rows: T[];
  columns: Column<T>[];
  actions?: (row: T) => ReactNode;
  searchable?: boolean;
  pageSize?: number;
  empty?: string;
  onRowClick?: (row: T) => void;
}) {
  const { t } = useT();
  const [q, setQ] = useState("");
  const [page, setPage] = useState(0);
  const filtered = useMemo(() => {
    if (!q.trim()) return rows;
    const needle = q.toLowerCase();
    return rows.filter((r) => JSON.stringify(r).toLowerCase().includes(needle));
  }, [rows, q]);
  const pages = Math.max(1, Math.ceil(filtered.length / pageSize));
  const current = Math.min(page, pages - 1);
  const slice = filtered.slice(current * pageSize, current * pageSize + pageSize);

  return (
    <div className="space-y-3">
      {searchable && rows.length > 5 && (
        <div className="relative max-w-xs">
          <Search className="absolute top-1/2 left-2.5 size-4 -translate-y-1/2 text-muted-foreground" />
          <Input
            placeholder={t("Search…")}
            value={q}
            onChange={(e) => {
              setQ(e.target.value);
              setPage(0);
            }}
            className="pl-8"
          />
        </div>
      )}
      <div className="overflow-x-auto rounded-lg border">
        <Table>
          <TableHeader>
            <TableRow>
              {columns.map((c) => (
                <TableHead key={c.key} className={cn(c.align === "right" && "text-right", c.className)}>
                  {t(c.header)}
                </TableHead>
              ))}
              {actions && <TableHead className="text-right">{t("Actions")}</TableHead>}
            </TableRow>
          </TableHeader>
          <TableBody>
            {slice.length === 0 && (
              <TableRow>
                <TableCell colSpan={columns.length + (actions ? 1 : 0)} className="py-8 text-center text-muted-foreground">
                  {t(empty)}
                </TableCell>
              </TableRow>
            )}
            {slice.map((row, i) => (
              <TableRow
                key={(row as { id?: string }).id ?? i}
                className={cn(onRowClick && "cursor-pointer")}
                onClick={onRowClick ? () => onRowClick(row) : undefined}
              >
                {columns.map((c) => (
                  <TableCell key={c.key} className={cn("align-top", c.align === "right" && "text-right tabular-nums", c.className)}>
                    {c.render ? c.render(row) : String((row as Record<string, unknown>)[c.key] ?? "—")}
                  </TableCell>
                ))}
                {actions && (
                  <TableCell className="text-right" onClick={(e) => e.stopPropagation()}>
                    <div className="flex flex-wrap justify-end gap-1">{actions(row)}</div>
                  </TableCell>
                )}
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </div>
      {pages > 1 && (
        <div className="flex items-center justify-end gap-2 text-sm text-muted-foreground">
          <span>
            {t("{n} rows · page {p} / {total}", { n: filtered.length, p: current + 1, total: pages })}
          </span>
          <Button size="icon-sm" variant="outline" disabled={current === 0} onClick={() => setPage(current - 1)} aria-label={t("Previous page")}>
            <ChevronLeft />
          </Button>
          <Button size="icon-sm" variant="outline" disabled={current >= pages - 1} onClick={() => setPage(current + 1)} aria-label={t("Next page")}>
            <ChevronRight />
          </Button>
        </div>
      )}
    </div>
  );
}

/* ------------------------------------------------------------------ forms */

export type Option = { value: string; label: string };
export type FieldDef = {
  name: string;
  label: string;
  type?: "text" | "number" | "date" | "datetime" | "month" | "textarea" | "select" | "checkbox" | "email" | "password" | "file";
  options?: (Option | string)[];
  required?: boolean;
  placeholder?: string;
  help?: string;
  defaultValue?: string | number | boolean | null;
  step?: string;
  /** Keep the raw string instead of converting (e.g. IDs). */
  raw?: boolean;
  showIf?: (values: Record<string, unknown>) => boolean;
};

export const opts = (values: string[]): Option[] => values.map((v) => ({ value: v, label: humanize(v) }));

export const selectClass =
  "h-10 w-full min-w-0 rounded-full border border-input bg-card px-4 py-1 text-sm outline-none focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50 dark:bg-input/30";

export function FieldInput({ f, value, onChange }: { f: FieldDef; value: unknown; onChange: (v: unknown) => void }) {
  const { t: tx } = useT();
  const id = `f-${f.name}`;
  const t = f.type ?? "text";
  if (t === "checkbox") {
    return (
      <label className="flex items-center gap-2 text-sm">
        <input id={id} type="checkbox" className="size-4 accent-primary" checked={!!value} onChange={(e) => onChange(e.target.checked)} />
        {tx(f.label)}
      </label>
    );
  }
  return (
    <div className="space-y-1.5">
      <Label htmlFor={id}>
        {tx(f.label)}
        {f.required && <span className="text-destructive"> *</span>}
      </Label>
      {t === "textarea" ? (
        <Textarea id={id} value={String(value ?? "")} placeholder={f.placeholder && tx(f.placeholder)} onChange={(e) => onChange(e.target.value)} />
      ) : t === "select" ? (
        <select id={id} className={selectClass} value={String(value ?? "")} onChange={(e) => onChange(e.target.value)}>
          <option value="">{f.required ? tx("Select…") : "—"}</option>
          {(f.options ?? []).map((o) => {
            const opt = typeof o === "string" ? { value: o, label: humanize(o) } : o;
            return (
              <option key={opt.value} value={opt.value}>
                {tx(opt.label)}
              </option>
            );
          })}
        </select>
      ) : t === "file" ? (
        <Input id={id} type="file" onChange={(e) => onChange(e.target.files?.[0] ?? null)} />
      ) : (
        <Input
          id={id}
          type={t === "datetime" ? "datetime-local" : t}
          step={f.step ?? (t === "number" ? "any" : undefined)}
          value={String(value ?? "")}
          placeholder={f.placeholder && tx(f.placeholder)}
          onChange={(e) => onChange(e.target.value)}
        />
      )}
      {f.help && <p className="text-xs text-muted-foreground">{tx(f.help)}</p>}
    </div>
  );
}

function initialValues(fields: FieldDef[]) {
  const v: Record<string, unknown> = {};
  for (const f of fields) v[f.name] = f.defaultValue ?? (f.type === "checkbox" ? false : "");
  return v;
}

/** Converts form strings into API values: numbers, IST date-times, nulls. */
export function toPayload(fields: FieldDef[], values: Record<string, unknown>) {
  const out: Record<string, unknown> = {};
  for (const f of fields) {
    if (f.showIf && !f.showIf(values)) continue;
    const v = values[f.name];
    if (f.type === "checkbox" || f.type === "file") out[f.name] = v ?? null;
    else if (v === "" || v === undefined || v === null) out[f.name] = null;
    else if (f.type === "number" && !f.raw) out[f.name] = Number(v);
    else if (f.type === "datetime") out[f.name] = istLocalToInstant(String(v));
    else out[f.name] = typeof v === "string" ? v.trim() : v;
  }
  return out;
}

export function FormDialog({
  title,
  description,
  fields,
  trigger,
  triggerVariant = "default",
  triggerSize = "default",
  submitLabel = "Save",
  onSubmit,
  onDone,
  success = "Saved",
}: {
  title: string;
  description?: ReactNode;
  fields: FieldDef[];
  trigger: ReactNode;
  triggerVariant?: "default" | "outline" | "secondary" | "ghost" | "destructive";
  triggerSize?: "default" | "sm" | "xs";
  submitLabel?: string;
  onSubmit: (payload: Record<string, unknown>) => Promise<unknown>;
  onDone?: () => void;
  success?: string;
}) {
  const { t } = useT();
  const [open, setOpen] = useState(false);
  const [values, setValues] = useState<Record<string, unknown>>(() => initialValues(fields));
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<string | null>(null);

  const openDialog = () => {
    setValues(initialValues(fields));
    setErr(null);
    setOpen(true);
  };

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    for (const f of fields) {
      if (f.required && (!f.showIf || f.showIf(values)) && (values[f.name] === "" || values[f.name] === null || values[f.name] === undefined)) {
        setErr(t("{field} is required", { field: t(f.label) }));
        return;
      }
    }
    setBusy(true);
    setErr(null);
    try {
      await onSubmit(toPayload(fields, values));
      toast.success(t(success));
      setOpen(false);
      onDone?.();
    } catch (ex) {
      setErr(errorMessage(ex));
    } finally {
      setBusy(false);
    }
  };

  return (
    <>
      <Button variant={triggerVariant} size={triggerSize} onClick={openDialog}>
        {tr(t, trigger)}
      </Button>
      <Dialog open={open} onOpenChange={setOpen}>
        <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-lg">
          <DialogHeader>
            <DialogTitle>{t(title)}</DialogTitle>
            {description && <DialogDescription>{tr(t, description)}</DialogDescription>}
          </DialogHeader>
          <form onSubmit={submit} className="space-y-4">
            {fields
              .filter((f) => !f.showIf || f.showIf(values))
              .map((f) => (
                <FieldInput key={f.name} f={f} value={values[f.name]} onChange={(v) => setValues((s) => ({ ...s, [f.name]: v }))} />
              ))}
            {err && <ErrorBox message={err} />}
            <DialogFooter>
              <Button type="button" variant="outline" onClick={() => setOpen(false)}>
                {t("Cancel")}
              </Button>
              <Button type="submit" disabled={busy}>
                {busy && <Loader2 className="animate-spin" />}
                {t(submitLabel)}
              </Button>
            </DialogFooter>
          </form>
        </DialogContent>
      </Dialog>
    </>
  );
}

/**
 * A button that runs an API action. With `confirm` it asks first; with `prompt`
 * it asks for a text input (e.g. a rejection reason) and passes it to `run`.
 */
export function ActionButton({
  children,
  run,
  confirm,
  prompt,
  promptRequired,
  variant = "outline",
  size = "xs",
  onDone,
  success = "Done",
  disabled,
}: {
  children: ReactNode;
  run: (input: string) => Promise<unknown>;
  confirm?: string;
  prompt?: string;
  promptRequired?: boolean;
  variant?: "default" | "outline" | "secondary" | "ghost" | "destructive";
  size?: "default" | "sm" | "xs";
  onDone?: () => void;
  success?: string;
  disabled?: boolean;
}) {
  const { t } = useT();
  const [open, setOpen] = useState(false);
  const [text, setText] = useState("");
  const [busy, setBusy] = useState(false);

  const exec = async () => {
    setBusy(true);
    const ok = await runAction(() => run(text), t(success));
    setBusy(false);
    if (ok) {
      setOpen(false);
      onDone?.();
    }
  };

  if (!confirm && !prompt) {
    return (
      <Button variant={variant} size={size} disabled={busy || disabled} onClick={exec}>
        {busy && <Loader2 className="animate-spin" />}
        {tr(t, children)}
      </Button>
    );
  }
  return (
    <>
      <Button
        variant={variant}
        size={size}
        disabled={disabled}
        onClick={() => {
          setText("");
          setOpen(true);
        }}
      >
        {tr(t, children)}
      </Button>
      <Dialog open={open} onOpenChange={setOpen}>
        <DialogContent className="sm:max-w-md">
          <DialogHeader>
            <DialogTitle>{typeof children === "string" ? t(children) : t("Confirm")}</DialogTitle>
            {confirm && <DialogDescription>{t(confirm)}</DialogDescription>}
          </DialogHeader>
          {prompt && (
            <div className="space-y-1.5">
              <Label htmlFor="action-prompt">{t(prompt)}</Label>
              <Textarea id="action-prompt" value={text} onChange={(e) => setText(e.target.value)} />
            </div>
          )}
          <DialogFooter>
            <Button variant="outline" onClick={() => setOpen(false)}>
              {t("Cancel")}
            </Button>
            <Button
              variant={variant === "destructive" ? "destructive" : "default"}
              disabled={busy || (promptRequired && !text.trim())}
              onClick={exec}
            >
              {busy && <Loader2 className="animate-spin" />}
              {t("Confirm")}
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </>
  );
}
