const TZ = "Asia/Kolkata";
export const money = (v: unknown) =>
  v === null || v === undefined ? "—" : `₹${Number(v).toLocaleString("en-IN", { maximumFractionDigits: 2 })}`;
export const num = (v: unknown) => (v === null || v === undefined ? "—" : Number(v).toLocaleString("en-IN", { maximumFractionDigits: 2 }));
export const pct = (v: unknown) => (v === null || v === undefined ? "—" : `${num(v)}%`);
export const dateTime = (v?: string | null) =>
  v ? new Date(v).toLocaleString("en-IN", { timeZone: TZ, day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" }) : "—";
export const date = (v?: string | null) => {
  if (!v) return "—";
  if (/^\d{4}-\d{2}-\d{2}$/.test(v)) {
    const [y, m, d] = v.split("-").map(Number);
    return new Date(Date.UTC(y, m - 1, d)).toLocaleDateString("en-IN", { timeZone: "UTC", day: "numeric", month: "short", year: "numeric" });
  }
  return new Date(v).toLocaleDateString("en-IN", { timeZone: TZ, day: "numeric", month: "short", year: "numeric" });
};
export const label = (v?: string | null) => (v ? v.replace(/_/g, " ").toLowerCase().replace(/^\w/, (c) => c.toUpperCase()) : "—");
export const todayIST = () => new Date().toLocaleDateString("en-CA", { timeZone: TZ });
export const addDays = (ymd: string, n: number) => {
  const [y, m, d] = ymd.split("-").map(Number);
  const t = new Date(Date.UTC(y, m - 1, d + n));
  return t.toISOString().slice(0, 10);
};
/** "YYYY-MM-DD" + "HH:mm" in IST → ISO instant. */
export const istInstant = (ymd: string, hm: string) => new Date(`${ymd}T${hm}:00+05:30`).toISOString();
