import { Badge, Card, ErrorText, Grid, H1, H2, Loading, P, Row, Screen, Stat } from "../components/ui";
import { date, money, num, pct } from "../lib/format";
import { useApi } from "../lib/useApi";

type Shareholder = { id: string; shareholderCode: string; name: string; status: string; totalShares: number; ownershipPercent: number; votingPercent: number; totalInvested: number };
type Hist = { numberOfShares: number; effectiveFrom: string; effectiveTo?: string; status: string };

export default function HoldingsScreen() {
  const me = useApi<Shareholder>("/api/shareholders/me");
  const hist = useApi<Hist[]>(me.data ? `/api/ownership/history?shareholderId=${me.data.id}` : null);
  return (
    <Screen refreshing={me.loading} onRefresh={() => { me.reload(); hist.reload(); }}>
      <H1>My holdings</H1>
      <ErrorText>{me.error}</ErrorText>
      {!me.data && me.loading && <Loading />}
      {me.data && (
        <>
          <Row left={`${me.data.name} · ${me.data.shareholderCode}`} right={<Badge value={me.data.status} />} />
          <Grid>
            <Stat title="Shares" value={num(me.data.totalShares)} />
            <Stat title="Ownership" value={pct(me.data.ownershipPercent)} />
            <Stat title="Voting power" value={pct(me.data.votingPercent)} />
            <Stat title="Invested" value={money(me.data.totalInvested)} />
          </Grid>
          <H2>Holding history</H2>
          <Card>
            {hist.data?.length === 0 && <P muted>No history.</P>}
            {hist.data?.map((h, i) => <Row key={i} left={`${num(h.numberOfShares)} shares`} sub={`${date(h.effectiveFrom)} – ${h.effectiveTo ? date(h.effectiveTo) : "now"}`} right={<Badge value={h.status} />} />)}
          </Card>
          <P small muted>Share certificates, investments and agreements are in the web app.</P>
        </>
      )}
    </Screen>
  );
}
