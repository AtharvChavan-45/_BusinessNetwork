const inr = new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR", maximumFractionDigits: 2 });
const num = new Intl.NumberFormat("en-IN", { maximumFractionDigits: 2 });

export const money = (v: unknown) => (v === null || v === undefined || v === "" ? "—" : inr.format(Number(v)));
export const number = (v: unknown) => (v === null || v === undefined || v === "" ? "—" : num.format(Number(v)));
export const pct = (v: unknown) => (v === null || v === undefined ? "—" : `${num.format(Number(v))}%`);

const TZ = "Asia/Kolkata";
export const dateTime = (v: unknown) =>
  v ? new Date(String(v)).toLocaleString("en-IN", { timeZone: TZ, dateStyle: "medium", timeStyle: "short" }) : "—";
export const date = (v: unknown) => {
  if (!v) return "—";
  const s = String(v);
  // Plain LocalDate strings must not be shifted by time zones.
  if (/^\d{4}-\d{2}-\d{2}$/.test(s)) {
    const [y, m, d] = s.split("-").map(Number);
    return new Date(Date.UTC(y, m - 1, d)).toLocaleDateString("en-IN", { timeZone: "UTC", dateStyle: "medium" });
  }
  return new Date(s).toLocaleDateString("en-IN", { timeZone: TZ, dateStyle: "medium" });
};
export const label = (v: unknown) =>
  v === null || v === undefined ? "—" : String(v).replace(/_/g, " ").toLowerCase().replace(/^\w/, (c) => c.toUpperCase());

/** Today's date in India as YYYY-MM-DD. */
export const todayIST = () => new Date().toLocaleDateString("en-CA", { timeZone: TZ });
export const monthIST = () => todayIST().slice(0, 7);

/** Converts a local "datetime-local" input value (interpreted as IST) to an ISO instant. */
export const istLocalToInstant = (v: string) => (v ? new Date(`${v}:00+05:30`).toISOString() : null);
