import { useState } from "react";
import { Alert } from "react-native";
import { Badge, Button, Card, Chips, Empty, ErrorText, Field, H1, H2, Loading, P, Row, Screen, Stat } from "../components/ui";
import { api, errorText } from "../lib/api";
import { date, label, money, num, todayIST } from "../lib/format";
import type { Salary } from "../lib/types";
import { useApi } from "../lib/useApi";

type Earnings = { estimatedTotal: number; explanation: string };
type Leave = { id: string; leaveType: string; startDate: string; endDate: string; status: string };
const LEAVE_TYPES = ["CASUAL", "SICK", "EARNED", "UNPAID", "OTHER"] as const;

export default function PayScreen() {
  const from = todayIST().slice(0, 8) + "01";
  const earn = useApi<Earnings>(`/api/workers/me/earnings?from=${from}&to=${todayIST()}`);
  const sal = useApi<Salary[]>("/api/salaries/me");
  const leaves = useApi<Leave[]>("/api/workers/me/leaves");
  const reload = () => { earn.reload(); sal.reload(); leaves.reload(); };
  return (
    <Screen refreshing={earn.loading || sal.loading} onRefresh={reload}>
      <H1>Pay & leave</H1>
      <ErrorText>{earn.error ?? sal.error}</ErrorText>
      <Stat title="Estimated earnings this month" value={money(earn.data?.estimatedTotal)} hint={earn.data?.explanation} />
      <H2>Salary</H2>
      {!sal.data && sal.loading && <Loading />}
      {sal.data?.length === 0 && <Empty>No salary records yet.</Empty>}
      {sal.data?.map((s) => (
        <Card key={s.id}>
          <Row left={`${date(s.periodStart)} – ${date(s.periodEnd)}`} sub={`${num(s.units)} units`} right={<Badge value={s.paymentStatus} />} />
          {s.components.map((c) => <Row key={c.id} left={`${c.componentType === "DEDUCTION" ? "−" : "+"} ${c.name}`} right={money(c.amount)} />)}
          <Row left="Total" right={money(s.totalSalary)} />
        </Card>
      ))}
      <H2>Leave</H2>
      <LeaveForm onDone={leaves.reload} />
      {leaves.data?.map((l) => <Row key={l.id} left={label(l.leaveType)} sub={`${date(l.startDate)} – ${date(l.endDate)}`} right={<Badge value={l.status} />} />)}
    </Screen>
  );
}

function LeaveForm({ onDone }: { onDone: () => void }) {
  const [type, setType] = useState<(typeof LEAVE_TYPES)[number]>("CASUAL");
  const [start, setStart] = useState(todayIST());
  const [end, setEnd] = useState(todayIST());
  const [reason, setReason] = useState("");
  const [busy, setBusy] = useState(false);
  return (
    <Card>
      <Chips value={type} onChange={setType} options={LEAVE_TYPES.map((t) => ({ value: t, label: label(t) }))} />
      <Field label="From (YYYY-MM-DD)" value={start} onChangeText={setStart} />
      <Field label="To (YYYY-MM-DD)" value={end} onChangeText={setEnd} />
      <Field label="Reason" value={reason} onChangeText={setReason} />
      <Button title="Request leave" busy={busy} onPress={async () => {
        setBusy(true);
        try {
          await api.post("/api/workers/me/leaves", { leaveType: type, startDate: start, endDate: end, reason: reason || null });
          Alert.alert("Leave requested");
          setReason("");
          onDone();
        } catch (e) {
          Alert.alert("Could not request leave", errorText(e));
        } finally {
          setBusy(false);
        }
      }} />
      <P small muted>Your manager approves leave requests.</P>
    </Card>
  );
}
