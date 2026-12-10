"use client";

import { Async, FormDialog, KeyValues, Notice, PageHeader, Section, StatusBadge, useFetch } from "@/components/kit";
import { api } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import { date, money } from "@/lib/format";

type Company = { id: string; companyName: string; cin?: string; pan?: string; gstNumber?: string; registeredAddress?: string; incorporationDate?: string; authorizedCapital?: number; status: string };

export default function CompanyPage() {
  const { hasRole } = useAuth();
  const q = useFetch<Company>("/api/company");
  return (
    <Async q={q}>
      {(c) => (
        <>
          <PageHeader
            title={c.companyName}
            description={<>Company registration details · <StatusBadge value={c.status} /></>}
            actions={hasRole("SUPER_ADMIN") && (
              <FormDialog title="Edit company details" trigger="Edit"
                fields={[
                  { name: "companyName", label: "Company name", required: true, defaultValue: c.companyName },
                  { name: "cin", label: "CIN", defaultValue: c.cin, placeholder: "U01100MH2026PTC123456" },
                  { name: "pan", label: "PAN", defaultValue: c.pan, placeholder: "ABCDE1234F" },
                  { name: "gstNumber", label: "GSTIN", defaultValue: c.gstNumber },
                  { name: "registeredAddress", label: "Registered office", type: "textarea", defaultValue: c.registeredAddress },
                  { name: "incorporationDate", label: "Incorporation date", type: "date", defaultValue: c.incorporationDate },
                  { name: "authorizedCapital", label: "Authorised capital (₹)", type: "number", defaultValue: c.authorizedCapital },
                  { name: "status", label: "Status", type: "select", options: ["PROPOSED", "INCORPORATION_PENDING", "ACTIVE", "DORMANT", "STRUCK_OFF"], defaultValue: c.status },
                ]}
                onSubmit={(v) => api.put("/api/company", v)} onDone={q.reload} />
            )}
          />
          <Section>
            <KeyValues cols={2} items={[
              ["CIN", c.cin], ["PAN", c.pan], ["GSTIN", c.gstNumber], ["Incorporated", date(c.incorporationDate)],
              ["Authorised capital", money(c.authorizedCapital)], ["Registered office", c.registeredAddress],
            ]} />
          </Section>
          <div className="mt-4">
            <Notice>Statutory filings (MCA forms, ROC returns, tax filings) are done outside this system. Upload the filed documents under Documents so they are versioned and hash-recorded.</Notice>
          </div>
        </>
      )}
    </Async>
  );
}
