"use client";

import { useParams } from "next/navigation";
import { useState } from "react";
import { PublicFooter, PublicHeader } from "@/components/public-header";
import { Async, KeyValues, useFetch } from "@/components/kit";
import { AvailabilityCalendar } from "@/components/booking/availability-calendar";
import { BookingPanel } from "@/components/booking/booking-panel";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { label, money } from "@/lib/format";
import type { ServiceView } from "@/lib/types";
import { useT } from "@/lib/i18n";
import { Gallery } from "@/components/photos";

export default function ServiceDetailPage() {
  const { id } = useParams<{ id: string }>();
  const svc = useFetch<ServiceView>(`/api/public/services/${id}`);
  const [selected, setSelected] = useState<string | null>(null);
  const { t } = useT();

  return (
    <div className="flex min-h-screen flex-col">
      <PublicHeader />
      <main className="mx-auto w-full max-w-[88rem] flex-1 px-4 py-10 sm:px-6 lg:px-10">
        <Async q={svc}>
          {(s) => (
            <>
              <div className={s.images?.length ? "grid items-start gap-8 lg:grid-cols-[1fr_1.1fr]" : ""}>
                <div>
                  <div className="text-sm text-muted-foreground">{s.businessName}</div>
                  <h1 className="mt-1 text-3xl font-semibold tracking-tight">{s.serviceName}</h1>
                  <div className="mt-2 flex flex-wrap items-center gap-2">
                    <span className="text-lg font-semibold">{s.priceLabel}</span>
                    <Badge variant="secondary">{t(label(s.pricingType))}</Badge>
                  </div>
                  <p className="mt-3 max-w-3xl text-muted-foreground">{s.description}</p>
                  {!!s.images?.length && (
                    <p className="mt-4 max-w-md text-xs text-muted-foreground">{t("Photos are illustrative and come from Wikimedia Commons under open licences.")}</p>
                  )}
                </div>
                {!!s.images?.length && <Gallery photos={s.images} />}
              </div>

              <div className="mt-8 grid gap-6 lg:grid-cols-[1fr_380px]">
                <Card>
                  <CardHeader>
                    <CardTitle>{t("Availability")}</CardTitle>
                  </CardHeader>
                  <CardContent>
                    <AvailabilityCalendar serviceId={s.id} selected={selected} onSelect={(d) => setSelected(d)} />
                  </CardContent>
                </Card>
                <div className="space-y-6">
                  <Card>
                    <CardHeader>
                      <CardTitle>{t("Book")}</CardTitle>
                    </CardHeader>
                    <CardContent>
                      <BookingPanel key={selected ?? "none"} service={s} date={selected} />
                    </CardContent>
                  </Card>
                  <Card>
                    <CardHeader>
                      <CardTitle>{t("Details")}</CardTitle>
                    </CardHeader>
                    <CardContent>
                      <KeyValues
                        cols={1}
                        items={[
                          ["Category", s.businessCategory],
                          ["Minimum quantity", `${s.minQuantity} ${s.unitLabel}`],
                          ["Max bookable at once", s.maxBookableQuantity ?? t("No limit")],
                          ...(s.hourlyRate ? ([["Hourly rate", money(s.hourlyRate)]] as [string, string][]) : []),
                          ...(s.customPricingNote ? ([["Pricing note", s.customPricingNote]] as [string, string][]) : []),
                          ["Equipment", s.assets.length ? s.assets.map((a) => `${a.assetName} ×${a.quantityRequired}`).join(", ") : t("None")],
                        ]}
                      />
                    </CardContent>
                  </Card>
                </div>
              </div>
            </>
          )}
        </Async>
      </main>
      <PublicFooter />
    </div>
  );
}
