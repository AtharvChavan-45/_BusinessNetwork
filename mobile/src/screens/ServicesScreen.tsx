import { useState } from "react";
import { Badge, Card, Empty, ErrorText, Field, H1, Loading, P, Screen } from "../components/ui";
import { PhotoView } from "../components/Photos";
import { useNav } from "../lib/nav";
import type { ServiceView } from "../lib/types";
import { useApi } from "../lib/useApi";

export default function ServicesScreen() {
  const nav = useNav();
  const [q, setQ] = useState("");
  const s = useApi<ServiceView[]>("/api/public/services");
  const term = q.trim().toLowerCase();
  const rows = (s.data ?? []).filter((x) => !term || `${x.serviceName} ${x.businessName} ${x.businessCategory}`.toLowerCase().includes(term));
  return (
    <Screen refreshing={s.loading} onRefresh={s.reload}>
      <H1>Services</H1>
      <Field label="Search services" value={q} onChangeText={setQ} placeholder="Chairs, tractor, catering…" />
      <ErrorText>{s.error}</ErrorText>
      {!s.data && s.loading && <Loading />}
      {s.data && rows.length === 0 && <Empty>No services match.</Empty>}
      {rows.map((x) => (
        <Card key={x.id} onPress={() => nav.navigate("ServiceDetail", { id: x.id, name: x.serviceName })}>
          {!!x.images?.length && <PhotoView photo={x.images[0]} style={{ height: 140, marginBottom: 10 }} />}
          <P>{x.serviceName}</P>
          <P small muted>{x.businessName} · {x.priceLabel}</P>
          {x.status !== "ACTIVE" && <Badge value={x.status} />}
        </Card>
      ))}
    </Screen>
  );
}
