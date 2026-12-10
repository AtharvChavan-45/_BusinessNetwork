import { Pressable, Text, View } from "react-native";
import { useTheme } from "../lib/theme";
import type { CalendarDay } from "../lib/types";

const WEEK = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"];
const LEGEND: [CalendarDay["status"], string][] = [["GREEN", "Available"], ["YELLOW", "Limited"], ["RED", "Full"], ["GREY", "Unavailable"]];

/** Month grid coloured by availability status. `month` is YYYY-MM. */
export function MonthCalendar({ month, days, selected, onSelect, onMonth }: {
  month: string; days: CalendarDay[]; selected: string | null; onSelect: (ymd: string) => void; onMonth: (m: string) => void;
}) {
  const t = useTheme();
  const [y, m] = month.split("-").map(Number);
  const first = new Date(Date.UTC(y, m - 1, 1));
  const lead = (first.getUTCDay() + 6) % 7;
  const count = new Date(Date.UTC(y, m, 0)).getUTCDate();
  const byDate = new Map(days.map((d) => [d.date, d]));
  const cells: (string | null)[] = [...Array(lead).fill(null), ...Array.from({ length: count }, (_, i) => `${month}-${String(i + 1).padStart(2, "0")}`)];
  while (cells.length % 7) cells.push(null);
  const shift = (n: number) => {
    const d = new Date(Date.UTC(y, m - 1 + n, 1));
    onMonth(`${d.getUTCFullYear()}-${String(d.getUTCMonth() + 1).padStart(2, "0")}`);
  };
  const title = first.toLocaleDateString("en-IN", { month: "long", year: "numeric", timeZone: "UTC" });

  return (
    <View style={{ gap: 8 }}>
      <View style={{ flexDirection: "row", justifyContent: "space-between", alignItems: "center" }}>
        <Pressable onPress={() => shift(-1)} accessibilityRole="button" accessibilityLabel="Previous month" hitSlop={12}><Text style={{ color: t.text, fontSize: 20 }}>‹</Text></Pressable>
        <Text style={{ color: t.text, fontWeight: "600" }}>{title}</Text>
        <Pressable onPress={() => shift(1)} accessibilityRole="button" accessibilityLabel="Next month" hitSlop={12}><Text style={{ color: t.text, fontSize: 20 }}>›</Text></Pressable>
      </View>
      <View style={{ flexDirection: "row" }}>
        {WEEK.map((w) => <Text key={w} style={{ flex: 1, textAlign: "center", color: t.muted, fontSize: 11 }}>{w}</Text>)}
      </View>
      {Array.from({ length: cells.length / 7 }, (_, r) => (
        <View key={r} style={{ flexDirection: "row", gap: 4 }}>
          {cells.slice(r * 7, r * 7 + 7).map((c, i) => {
            if (!c) return <View key={i} style={{ flex: 1, aspectRatio: 1 }} />;
            const d = byDate.get(c);
            const status = d?.status ?? "GREY";
            const on = c === selected;
            return (
              <Pressable key={c} disabled={status === "GREY" || status === "RED"} onPress={() => onSelect(c)}
                accessibilityRole="button" accessibilityLabel={`${c}, ${LEGEND.find((l) => l[0] === status)?.[1]}${d?.maximum != null ? `, ${d.available} of ${d.maximum} free` : ""}`}
                accessibilityState={{ selected: on, disabled: status === "GREY" || status === "RED" }}
                style={{ flex: 1, aspectRatio: 1, borderRadius: 8, alignItems: "center", justifyContent: "center",
                  backgroundColor: t.avail[status] + "55", borderWidth: on ? 2 : 0, borderColor: t.text }}>
                <Text style={{ color: t.text, fontSize: 13, fontWeight: on ? "700" : "400" }}>{Number(c.slice(8))}</Text>
                {d && d.maximum != null && status !== "GREY" && <Text style={{ color: t.muted, fontSize: 9 }}>{d.available}</Text>}
              </Pressable>
            );
          })}
        </View>
      ))}
      <View style={{ flexDirection: "row", flexWrap: "wrap", gap: 12 }}>
        {LEGEND.map(([s, l]) => (
          <View key={s} style={{ flexDirection: "row", alignItems: "center", gap: 4 }}>
            <View style={{ width: 10, height: 10, borderRadius: 3, backgroundColor: t.avail[s] }} />
            <Text style={{ color: t.muted, fontSize: 11 }}>{l}</Text>
          </View>
        ))}
      </View>
    </View>
  );
}
