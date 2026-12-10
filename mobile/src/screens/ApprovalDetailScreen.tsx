import { useState } from "react";
import { Alert, View } from "react-native";
import type { NativeStackScreenProps } from "@react-navigation/native-stack";
import { Badge, Button, Card, ErrorText, Field, H1, H2, Loading, P, Row, Screen } from "../components/ui";
import { api, errorText } from "../lib/api";
import { useAuth } from "../lib/auth";
import { dateTime, label, money, pct } from "../lib/format";
import type { RootStack } from "../lib/nav";
import { useTheme } from "../lib/theme";
import type { ApprovalDetail } from "../lib/types";
import { useApi } from "../lib/useApi";

type Props = NativeStackScreenProps<RootStack, "ApprovalDetail">;

export default function ApprovalDetailScreen({ route }: Props) {
  const { id } = route.params;
  const t = useTheme();
  const { has } = useAuth();
  const q = useApi<ApprovalDetail>(`/api/approvals/${id}`);
  const [comment, setComment] = useState("");
  const [busy, setBusy] = useState(false);

  if (!q.data) return <Screen>{q.error ? <ErrorText>{q.error}</ErrorText> : <Loading />}</Screen>;
  const { approval: a, voters, myChoice, canVote } = q.data;
  const vote = (choice: "APPROVE" | "REJECT" | "ABSTAIN") =>
    Alert.alert(`${label(choice)}?`, "Votes are final once cast.", [
      { text: "Back", style: "cancel" },
      { text: label(choice), onPress: async () => {
        setBusy(true);
        try {
          await api.post(`/api/approvals/${id}/votes`, { choice, comment: comment || null });
          Alert.alert(`Vote recorded: ${label(choice)}`);
          q.reload();
        } catch (e) {
          Alert.alert("Could not vote", errorText(e));
        } finally {
          setBusy(false);
        }
      } },
    ]);
  const bar = (v: number, color: string) => <View style={{ width: `${Math.min(100, Number(v))}%`, backgroundColor: color, height: 8 }} />;

  return (
    <Screen refreshing={q.loading} onRefresh={q.reload}>
      <H1>{a.title}</H1>
      <Row left={label(a.type)} sub={a.requestedByName ? `Requested by ${a.requestedByName}` : undefined} right={<Badge value={a.status} />} />
      {a.amount != null && <P>Amount: {money(a.amount)}</P>}
      {!!a.description && <P>{a.description}</P>}
      {a.statutoryNote ? <P small muted>{a.statutoryNote}</P> : null}
      <Card>
        <P>Approve {pct(a.approvalPercentage)} · Reject {pct(a.rejectionPercentage)} · Needs {pct(a.requiredPercentage)}</P>
        <View style={{ flexDirection: "row", borderRadius: 4, overflow: "hidden", backgroundColor: t.border, gap: 2 }}
          accessibilityLabel={`Approve ${pct(a.approvalPercentage)}, reject ${pct(a.rejectionPercentage)}`}>
          {bar(a.approvalPercentage, t.good)}
          {bar(a.rejectionPercentage, t.bad)}
        </View>
        <P small muted>Deadline {dateTime(a.deadline)}</P>
      </Card>
      <H2>Your vote</H2>
      {myChoice ? (
        <P>You voted: {label(myChoice)}.</P>
      ) : canVote ? (
        <Card>
          <Field label="Comment (optional)" value={comment} onChangeText={setComment} multiline />
          <Button title="Approve" busy={busy} onPress={() => vote("APPROVE")} />
          <Button title="Reject" variant="danger" busy={busy} onPress={() => vote("REJECT")} />
          <Button title="Abstain" variant="outline" busy={busy} onPress={() => vote("ABSTAIN")} />
        </Card>
      ) : (
        <P muted>{has("SHAREHOLDER") ? "You are not an eligible voter for this decision, or voting has closed." : "Only shareholders vote. You can follow progress here."}</P>
      )}
      <H2>Votes</H2>
      <Card>
        {voters.map((v) => (
          <Row key={v.shareholderId} left={v.name} sub={`${pct(v.votingPower)} voting power${v.comment ? ` · “${v.comment}”` : ""}`}
            right={v.choice ? <Badge value={v.choice === "APPROVE" ? "APPROVED" : v.choice === "REJECT" ? "REJECTED" : "ABSTAINED"} /> : <P small muted>Not voted</P>} />
        ))}
      </Card>
    </Screen>
  );
}
