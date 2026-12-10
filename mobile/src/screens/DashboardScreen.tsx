// Dashboard endpoints return loosely-typed summary maps, hence `any` below.
import { Alert, View } from "react-native";
import { Badge, Button, Card, Chips, ErrorText, Grid, H1, H2, Loading, P, Row, Screen, Stat } from "../components/ui";
import { ROLE_LABEL, ROLE_ORDER, useAuth, type Role } from "../lib/auth";
import { api, errorText } from "../lib/api";
import { date, dateTime, label, money, num, pct } from "../lib/format";
import { useNav } from "../lib/nav";
import { useApi } from "../lib/useApi";

const ENDPOINT: Record<Role, string> = {
  SUPER_ADMIN: "/api/dashboard/admin", ADMIN: "/api/dashboard/admin", ACCOUNTANT: "/api/dashboard/accountant",
  SHAREHOLDER: "/api/dashboard/shareholder", WORKER: "/api/dashboard/worker", CUSTOMER: "/api/dashboard/customer",
};

export default function DashboardScreen() {
  const { user, role, setRole } = useAuth();
  const q = useApi<any>(role ? ENDPOINT[role] : null);
  const roles = ROLE_ORDER.filter((r) => user?.roles.includes(r));
  return (
    <Screen refreshing={q.loading} onRefresh={q.reload}>
      <H1>Hi, {user?.fullName.split(" ")[0]}</H1>
      {roles.length > 1 && role && (
        <View style={{ gap: 6 }}>
          <P small muted>Dashboard view</P>
          <Chips value={role} onChange={setRole} options={roles.map((r) => ({ value: r, label: ROLE_LABEL[r] }))} />
        </View>
      )}
      <ErrorText>{q.error}</ErrorText>
      {!q.data && q.loading && <Loading />}
      {q.data && role && <Body role={role} d={q.data} reload={q.reload} />}
    </Screen>
  );
}

function Body({ role, d, reload }: { role: Role; d: any; reload: () => void }) {
  const nav = useNav();
  switch (role) {
    case "SUPER_ADMIN":
    case "ADMIN":
      return (
        <>
          <Grid>
            <Stat title="Revenue (month)" value={money(d.monthRevenue)} />
            <Stat title="Expenses (month)" value={money(d.monthExpenses)} />
            <Stat title="Net profit (month)" value={money(d.monthNetProfit)} />
            <Stat title="Cash & bank" value={money(d.cashAndBank)} />
            <Stat title="Pending bookings" value={d.pendingBookings} />
            <Stat title="Open votes" value={d.pendingApprovals} />
            <Stat title="Open complaints" value={d.openComplaints} />
            <Stat title="Work to verify" value={d.unverifiedWork} />
          </Grid>
          <H2>Upcoming bookings</H2>
          <Card>
            {(d.upcomingBookings ?? []).length === 0 && <P muted>No upcoming bookings.</P>}
            {(d.upcomingBookings ?? []).map((b: any) => (
              <Row key={b.id} left={`${b.booking_number} · ${b.customer ?? "—"}`} sub={`${b.business ?? ""} · ${dateTime(b.service_start)}`} right={<Badge value={b.booking_status} />} />
            ))}
          </Card>
          <P small muted>Full administration (users, finance, closing, documents) is in the web app.</P>
        </>
      );
    case "ACCOUNTANT":
      return (
        <>
          <Grid>
            <Stat title="Revenue (month)" value={money(d.monthRevenue)} />
            <Stat title="Expenses (month)" value={money(d.monthExpenses)} />
            <Stat title="Net profit (month)" value={money(d.monthNetProfit)} />
            <Stat title="Cash & bank" value={money(d.cashAndBank)} />
            <Stat title="Receivables" value={money(d.receivables)} />
            <Stat title="Trial balance" value={d.trialBalanceBalanced ? "Balanced" : "Not balanced"} />
            <Stat title="Expenses to approve" value={d.pendingExpenses} />
            <Stat title="Salaries to pay" value={d.salariesToPay} />
          </Grid>
          <P small muted>Journals, statements, reconciliation and closing are in the web app.</P>
        </>
      );
    case "SHAREHOLDER":
      return (
        <>
          {d.pendingVotes?.length > 0 && (
            <Card>
              <P>You have {d.pendingVotes.length} open vote{d.pendingVotes.length > 1 ? "s" : ""}.</P>
              {d.pendingVotes.map((v: any) => (
                <Button key={v.id} variant="outline" title={`Vote: ${v.title}`} onPress={() => nav.navigate("ApprovalDetail", { id: v.id })} />
              ))}
            </Card>
          )}
          {d.me && (
            <Grid>
              <Stat title="My shares" value={num(d.me.totalShares)} hint={d.me.shareholderCode} />
              <Stat title="Ownership" value={pct(d.me.ownershipPercent)} hint={`Voting ${pct(d.me.votingPercent)}`} />
              <Stat title="Invested" value={money(d.myInvestments)} />
              <Stat title="Dividends received" value={money(d.myDividendsPaid)} />
            </Grid>
          )}
          <Grid>
            <Stat title="Company revenue (month)" value={money(d.monthRevenue)} />
            <Stat title="Net profit (month)" value={money(d.monthNetProfit)} />
          </Grid>
        </>
      );
    case "WORKER":
      return <WorkerBody d={d} reload={reload} />;
    case "CUSTOMER":
      return (
        <>
          <Grid>
            <Stat title="Bookings" value={d.totalBookings} />
            <Stat title="Total paid" value={money(d.totalPaid)} />
            <Stat title="Outstanding" value={money(d.outstanding)} />
            <Stat title="Open complaints" value={d.openComplaints} />
          </Grid>
          <H2>Your bookings</H2>
          <Card>
            {(d.upcomingBookings ?? []).length === 0 && <P muted>No bookings yet. Browse services to book.</P>}
            {(d.upcomingBookings ?? []).map((b: any) => (
              <Row key={b.id ?? b.booking_number} left={`${b.booking_number} · ${b.business_name}`} sub={`${dateTime(b.service_start)} · ${money(b.total_amount)}`} right={<Badge value={b.booking_status} />} />
            ))}
          </Card>
        </>
      );
  }
}

function WorkerBody({ d, reload }: { d: any; reload: () => void }) {
  const att = d.todayAttendance?.[0];
  const act = async (path: string, msg: string) => {
    try {
      await api.post(path);
      Alert.alert(msg);
      reload();
    } catch (e) {
      Alert.alert("Could not complete", errorText(e));
    }
  };
  return (
    <>
      <Grid>
        <Stat title="Role" value={d.profile?.designation ?? "—"} hint={d.profile ? `${d.profile.employee_code} · ${label(d.profile.salary_type)}` : undefined} />
        <Stat title="Days present (month)" value={d.monthDaysPresent} hint={`${num(d.monthHours)} hours`} />
      </Grid>
      <Card>
        <H2>Today</H2>
        <P muted>{att ? `In ${dateTime(att.check_in)}${att.check_out ? ` · Out ${dateTime(att.check_out)}` : ""}` : "Not checked in yet."}</P>
        <View style={{ flexDirection: "row", gap: 8 }}>
          <View style={{ flex: 1 }}><Button title="Check in" disabled={!!att?.check_in} onPress={() => act("/api/workers/me/check-in", "Checked in")} /></View>
          <View style={{ flex: 1 }}><Button title="Check out" variant="outline" disabled={!att?.check_in || !!att?.check_out} onPress={() => act("/api/workers/me/check-out", "Checked out")} /></View>
        </View>
      </Card>
      <H2>Today&apos;s assignments</H2>
      <Card>
        {(d.todayAssignments ?? []).length === 0 && <P muted>No work assigned for today.</P>}
        {(d.todayAssignments ?? []).map((a: any) => (
          <Row key={a.id} left={a.work_description} sub={`${dateTime(a.scheduled_start)} – ${dateTime(a.scheduled_end)}`} right={<Badge value={a.work_status} />} />
        ))}
      </Card>
      <H2>Recent salary</H2>
      <Card>
        {(d.recentSalaries ?? []).length === 0 && <P muted>No salary records yet.</P>}
        {(d.recentSalaries ?? []).map((s: any) => (
          <Row key={s.id} left={`${date(s.period_start)} – ${date(s.period_end)}`} sub={money(s.total_salary)} right={<Badge value={s.payment_status} />} />
        ))}
      </Card>
    </>
  );
}
