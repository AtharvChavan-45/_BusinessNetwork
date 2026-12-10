"use client";

import { BarsChart, LinesChart } from "@/components/charts";
import { Section } from "@/components/kit";
import { money } from "@/lib/format";

export type FinanceBlock = {
  monthRevenue: number; monthExpenses: number; monthNetProfit: number; cashAndBank: number;
  monthlyTrend: { month: string; revenue: number; expenses: number }[];
  revenueByBusiness: { business_id: string; business_name: string; revenue: number; expenses: number }[];
  dailyRevenue: { day: string; revenue: number }[];
};

export function FinanceCharts({ d }: { d: FinanceBlock }) {
  return (
    <div className="grid gap-4 lg:grid-cols-2">
      <Section title="Revenue vs expenses by month" description="Posted ledger amounts, last six months.">
        <BarsChart
          data={d.monthlyTrend}
          x="month"
          series={[
            { key: "revenue", label: "Revenue", slot: 1 },
            { key: "expenses", label: "Expenses", slot: 2 },
          ]}
        />
      </Section>
      <Section title="This month by business">
        <BarsChart
          data={d.revenueByBusiness.map((b) => ({ ...b, name: b.business_name.replace(" (Demo)", "") }))}
          x="name"
          series={[
            { key: "revenue", label: "Revenue", slot: 1 },
            { key: "expenses", label: "Expenses", slot: 2 },
          ]}
        />
      </Section>
      {d.dailyRevenue.length > 1 && (
        <Section title="Daily revenue this month" className="lg:col-span-2">
          <LinesChart data={d.dailyRevenue} x="day" series={[{ key: "revenue", label: "Revenue", slot: 1 }]} />
        </Section>
      )}
    </div>
  );
}

export const profitTone = (v: number) => (v >= 0 ? "good" : "bad") as "good" | "bad";
export { money };
