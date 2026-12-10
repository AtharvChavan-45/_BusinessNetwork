import { useState } from "react";
import { Badge, Card, Chips, Empty, ErrorText, H1, Loading, P, Row, Screen } from "../components/ui";
import type { Page } from "../lib/api";
import { dateTime, money, pct } from "../lib/format";
import { useNav } from "../lib/nav";
import type { ApprovalSummary } from "../lib/types";
import { useApi } from "../lib/useApi";

type Tab = "PENDING" | "ALL";

export default function ApprovalsScreen() {
  const nav = useNav();
  const [tab, setTab] = useState<Tab>("PENDING");
  const q = useApi<Page<ApprovalSummary>>(`/api/approvals?size=100${tab === "PENDING" ? "&status=PENDING" : ""}`);
  return (
    <Screen refreshing={q.loading} onRefresh={q.reload}>
      <H1>Votes & approvals</H1>
      <Chips value={tab} onChange={setTab} options={[{ value: "PENDING", label: "Open" }, { value: "ALL", label: "All" }]} />
      <ErrorText>{q.error}</ErrorText>
      {!q.data && q.loading && <Loading />}
      {q.data?.content.length === 0 && <Empty>Nothing here.</Empty>}
      {q.data?.content.map((a) => (
        <Card key={a.id} onPress={() => nav.navigate("ApprovalDetail", { id: a.id })}>
          <Row left={a.title} sub={`${a.type.replace(/_/g, " ").toLowerCase()}${a.amount != null ? ` · ${money(a.amount)}` : ""}`} right={<Badge value={a.status} />} />
          <P small muted>Approve {pct(a.approvalPercentage)} of {pct(a.requiredPercentage)} needed · Deadline {dateTime(a.deadline)}</P>
        </Card>
      ))}
    </Screen>
  );
}
