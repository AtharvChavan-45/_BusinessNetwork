import { useState } from "react";
import { Alert } from "react-native";
import { Badge, Button, Card, Empty, ErrorText, Field, H1, Loading, P, Row, Screen } from "../components/ui";
import { api, errorText } from "../lib/api";
import { date, dateTime } from "../lib/format";
import type { Assignment } from "../lib/types";
import { useApi } from "../lib/useApi";

export default function WorkScreen() {
  const q = useApi<Assignment[]>("/api/workers/me/assignments");
  const [open, setOpen] = useState<string | null>(null);
  return (
    <Screen refreshing={q.loading} onRefresh={q.reload}>
      <H1>My work</H1>
      <P muted>Start a job, then submit what you did. Only verified work counts towards pay.</P>
      <ErrorText>{q.error}</ErrorText>
      {!q.data && q.loading && <Loading />}
      {q.data && q.data.length === 0 && <Empty>No work assigned.</Empty>}
      {q.data?.map((a) => (
        <Card key={a.id}>
          <Row left={a.workDescription} sub={a.scheduledStart ? `${dateTime(a.scheduledStart)} – ${dateTime(a.scheduledEnd)}` : date(a.workDate)} right={<Badge value={a.workStatus} />} />
          {a.rejectionReason ? <P small>Rejected: {a.rejectionReason}</P> : null}
          {a.workStatus === "ASSIGNED" && <Button title="Start" variant="outline" onPress={() => api.post(`/api/work-assignments/${a.id}/start`).then(q.reload, (e) => Alert.alert("Could not start", errorText(e)))} />}
          {["ASSIGNED", "IN_PROGRESS", "REJECTED"].includes(a.workStatus) && (open === a.id
            ? <SubmitForm id={a.id} onDone={() => { setOpen(null); q.reload(); }} />
            : <Button title="Submit completed work" onPress={() => setOpen(a.id)} />)}
        </Card>
      ))}
    </Screen>
  );
}

function SubmitForm({ id, onDone }: { id: string; onDone: () => void }) {
  const [v, setV] = useState({ hoursWorked: "", tripsCompleted: "", eventsCompleted: "", completionNotes: "" });
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const n = (s: string) => (s.trim() === "" ? null : Number(s));
  const set = (k: keyof typeof v) => (t: string) => setV({ ...v, [k]: t });
  return (
    <>
      <Field label="Hours worked" keyboardType="decimal-pad" value={v.hoursWorked} onChangeText={set("hoursWorked")} />
      <Field label="Trips completed" keyboardType="number-pad" value={v.tripsCompleted} onChangeText={set("tripsCompleted")} />
      <Field label="Events completed" keyboardType="number-pad" value={v.eventsCompleted} onChangeText={set("eventsCompleted")} />
      <Field label="Notes" value={v.completionNotes} onChangeText={set("completionNotes")} multiline />
      <ErrorText>{err}</ErrorText>
      <Button title="Submit for verification" busy={busy} onPress={async () => {
        setBusy(true);
        try {
          await api.post(`/api/work-assignments/${id}/submit`, {
            hoursWorked: n(v.hoursWorked), tripsCompleted: n(v.tripsCompleted), eventsCompleted: n(v.eventsCompleted), completionNotes: v.completionNotes || null,
          });
          Alert.alert("Submitted for verification");
          onDone();
        } catch (e) {
          setErr(errorText(e));
        } finally {
          setBusy(false);
        }
      }} />
    </>
  );
}
