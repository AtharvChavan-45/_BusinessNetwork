"use client";

import { Bar, BarChart, CartesianGrid, Legend, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import { money, number } from "@/lib/format";

export type Series = { key: string; label: string; slot: 1 | 2 | 3 | 4 };

const axis = { stroke: "var(--chart-text)", fontSize: 12, tickLine: false, axisLine: false } as const;
const compact = new Intl.NumberFormat("en-IN", { notation: "compact", maximumFractionDigits: 1 });

function TooltipBox({ active, payload, label, currency }: {
  active?: boolean; payload?: { name: string; value: number; color: string }[]; label?: string; currency: boolean;
}) {
  if (!active || !payload?.length) return null;
  return (
    <div className="rounded-lg border bg-popover px-3 py-2 text-xs shadow-md">
      <div className="mb-1 font-medium text-foreground">{label}</div>
      {payload.map((p) => (
        <div key={p.name} className="flex items-center gap-2 text-foreground">
          <span className="inline-block size-2.5 rounded-sm" style={{ background: p.color }} />
          <span className="text-muted-foreground">{p.name}</span>
          <span className="ml-auto pl-3 font-medium tabular-nums">{currency ? money(p.value) : number(p.value)}</span>
        </div>
      ))}
    </div>
  );
}

/** Grouped bars on one shared axis. Legend only when there are two or more series. */
export function BarsChart({ data, x, series, currency = true, height = 260 }: {
  data: Record<string, unknown>[]; x: string; series: Series[]; currency?: boolean; height?: number;
}) {
  return (
    <div style={{ height }} role="img" aria-label={`Bar chart of ${series.map((s) => s.label).join(" and ")}`}>
      <ResponsiveContainer width="100%" height="100%">
        <BarChart data={data} barGap={2} margin={{ top: 8, right: 8, left: 0, bottom: 0 }}>
          <CartesianGrid vertical={false} stroke="var(--chart-grid)" />
          <XAxis dataKey={x} {...axis} />
          <YAxis {...axis} width={56} tickFormatter={(v) => compact.format(v)} />
          <Tooltip cursor={{ fill: "var(--muted)", opacity: 0.5 }} content={<TooltipBox currency={currency} />} />
          {series.length > 1 && <Legend iconType="square" iconSize={10} wrapperStyle={{ fontSize: 12, color: "var(--chart-text)" }} />}
          {series.map((s) => (
            <Bar key={s.key} dataKey={s.key} name={s.label} fill={`var(--series-${s.slot})`} radius={[4, 4, 0, 0]} maxBarSize={28} />
          ))}
        </BarChart>
      </ResponsiveContainer>
    </div>
  );
}

export function LinesChart({ data, x, series, currency = true, height = 240 }: {
  data: Record<string, unknown>[]; x: string; series: Series[]; currency?: boolean; height?: number;
}) {
  return (
    <div style={{ height }} role="img" aria-label={`Line chart of ${series.map((s) => s.label).join(" and ")}`}>
      <ResponsiveContainer width="100%" height="100%">
        <LineChart data={data} margin={{ top: 8, right: 12, left: 0, bottom: 0 }}>
          <CartesianGrid vertical={false} stroke="var(--chart-grid)" />
          <XAxis dataKey={x} {...axis} />
          <YAxis {...axis} width={56} tickFormatter={(v) => compact.format(v)} />
          <Tooltip cursor={{ stroke: "var(--chart-text)", strokeDasharray: "3 3" }} content={<TooltipBox currency={currency} />} />
          {series.length > 1 && <Legend iconType="plainline" wrapperStyle={{ fontSize: 12, color: "var(--chart-text)" }} />}
          {series.map((s) => (
            <Line key={s.key} dataKey={s.key} name={s.label} stroke={`var(--series-${s.slot})`} strokeWidth={2}
              dot={{ r: 4, strokeWidth: 2, stroke: "var(--card)" }} activeDot={{ r: 5 }} type="monotone" />
          ))}
        </LineChart>
      </ResponsiveContainer>
    </div>
  );
}

/** Horizontal share bars (e.g. ownership %): label + value text, one hue. */
export function ShareBars({ rows }: { rows: { label: string; value: number; detail?: string }[] }) {
  const max = Math.max(100, ...rows.map((r) => r.value));
  return (
    <div className="space-y-3">
      {rows.map((r) => (
        <div key={r.label} className="text-sm">
          <div className="mb-1 flex justify-between gap-2">
            <span className="truncate">{r.label}</span>
            <span className="font-medium tabular-nums">{number(r.value)}%{r.detail && <span className="ml-2 font-normal text-muted-foreground">{r.detail}</span>}</span>
          </div>
          <div className="h-2 rounded-full bg-muted" title={`${r.label}: ${number(r.value)}%`}>
            <div className="h-2 rounded-full" style={{ width: `${(r.value / max) * 100}%`, background: "var(--series-1)" }} />
          </div>
        </div>
      ))}
    </div>
  );
}
