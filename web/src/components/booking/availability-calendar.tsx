"use client";

import { useCallback, useState } from "react";
import { useTheme } from "next-themes";
import FullCalendar, { type DatesSetInfo, type DayCellInfo } from "@fullcalendar/react";
import dayGridPlugin from "@fullcalendar/react/daygrid";
import interactionPlugin from "@fullcalendar/react/interaction";
import classicThemePlugin from "@fullcalendar/react/themes/classic";
import "@fullcalendar/react/skeleton.css";
import "@fullcalendar/react/themes/classic/theme.css";
import "@fullcalendar/react/themes/classic/palette.css";
import { api } from "@/lib/api";
import { useT } from "@/lib/i18n";

type Day = { date: string; status: "GREEN" | "YELLOW" | "RED" | "GREY"; available: number; maximum: number | null };

const pad = (n: number) => String(n).padStart(2, "0");
const ymd = (d: Date) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
/**
 * Day-cell dates in FullCalendar v7 may be "date markers" (UTC fields hold the wall-clock
 * date). Cells start at midnight, so whichever representation reads 00:00 is the right one.
 */
const cellYmd = (d: Date) =>
  d.getHours() === 0 && d.getMinutes() === 0 ? ymd(d) : `${d.getUTCFullYear()}-${pad(d.getUTCMonth() + 1)}-${pad(d.getUTCDate())}`;

export const AVAILABILITY_LEGEND = [
  { status: "GREEN", label: "Available", cls: "bg-green-600/60" },
  { status: "YELLOW", label: "Limited / partly booked", cls: "bg-yellow-500/70" },
  { status: "RED", label: "Fully booked", cls: "bg-red-600/60" },
  { status: "GREY", label: "Unavailable / past", cls: "bg-neutral-500/40" },
];

export function AvailabilityCalendar({ serviceId, selected, onSelect }: { serviceId: string; selected: string | null; onSelect: (date: string, day?: Day) => void }) {
  const [days, setDays] = useState<Record<string, Day>>({});
  const [error, setError] = useState<string | null>(null);
  const { resolvedTheme } = useTheme();
  const { t } = useT();

  const onDates = useCallback(
    async (arg: DatesSetInfo) => {
      // The month view's "currentStart" is the first day of the displayed month.
      const month = cellYmd(arg.view.currentStart).slice(0, 7);
      try {
        const { data } = await api.get<Day[]>(`/api/public/services/${serviceId}/calendar`, { params: { month } });
        setDays((prev) => ({ ...prev, ...Object.fromEntries(data.map((d) => [d.date, d])) }));
        setError(null);
      } catch {
        setError("Could not load availability.");
      }
    },
    [serviceId],
  );

  const cellClass = (arg: DayCellInfo) => {
    const key = cellYmd(arg.date);
    const d = days[key];
    const out = [d ? `avail-${d.status}` : ""];
    if (key === selected) out.push("is-selected");
    return out.join(" ");
  };

  return (
    <div className="fbn-cal" data-color-scheme={resolvedTheme === "dark" ? "dark" : "light"}>
      <FullCalendar
        plugins={[dayGridPlugin, interactionPlugin, classicThemePlugin]}
        initialView="dayGridMonth"
        height="auto"
        fixedWeekCount={false}
        headerToolbar={{ left: "title", center: "", right: "prev,next today" }}
        datesSet={onDates}
        dayCellClass={cellClass}
        dayCellTopContent={(arg: DayCellInfo) => {
          const d = days[cellYmd(arg.date)];
          return (
            <span className="text-xs">
              {arg.dayNumberText}
              {d && d.status !== "GREY" && d.maximum !== null && (
                <span className="ml-1 text-[10px] text-muted-foreground" title={`${d.available} of ${d.maximum} available`}>
                  ({d.available}/{d.maximum})
                </span>
              )}
            </span>
          );
        }}
        dateClick={(info) => {
          const d = days[info.dateStr];
          if (d?.status === "GREY") return;
          onSelect(info.dateStr, d);
        }}
      />
      {error && <p className="mt-2 text-sm text-destructive">{t(error)}</p>}
      <ul className="mt-3 flex flex-wrap gap-x-4 gap-y-1 text-xs text-muted-foreground" aria-label={t("Calendar legend")}>
        {AVAILABILITY_LEGEND.map((l) => (
          <li key={l.status} className="flex items-center gap-1.5">
            <span className={`inline-block size-3 rounded-sm ${l.cls}`} />
            {t(l.label)}
          </li>
        ))}
      </ul>
    </div>
  );
}
