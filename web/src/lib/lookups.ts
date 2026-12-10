"use client";

import { useMemo } from "react";
import { useFetch, type Option } from "@/components/kit";

/** Option lists for selects, loaded from the API (each returns [] while loading or if forbidden). */
export function useBusinessOptions(enabled = true) {
  const q = useFetch<{ id: string; businessName: string }[]>(enabled ? "/api/businesses" : null);
  return useMemo<Option[]>(() => (q.data ?? []).map((b) => ({ value: b.id, label: b.businessName })), [q.data]);
}
export function useWorkerOptions(enabled = true) {
  const q = useFetch<{ id: string; name: string; employeeCode: string }[]>(enabled ? "/api/workers" : null);
  return useMemo<Option[]>(() => (q.data ?? []).map((w) => ({ value: w.id, label: `${w.employeeCode} · ${w.name}` })), [q.data]);
}
export function useShareholderOptions(enabled = true) {
  const q = useFetch<{ id: string; name: string; shareholderCode: string }[]>(enabled ? "/api/shareholders" : null);
  return useMemo<Option[]>(() => (q.data ?? []).map((s) => ({ value: s.id, label: `${s.shareholderCode} · ${s.name}` })), [q.data]);
}
export function useAssetOptions(enabled = true) {
  const q = useFetch<{ id: string; assetName: string; assetCode: string }[]>(enabled ? "/api/assets" : null);
  return useMemo<Option[]>(() => (q.data ?? []).map((a) => ({ value: a.id, label: `${a.assetCode} · ${a.assetName}` })), [q.data]);
}
export function useDocumentOptions(type?: string, enabled = true) {
  const q = useFetch<{ content: { id: string; documentName: string; documentType: string }[] }>(
    enabled ? `/api/documents?size=200${type ? `&type=${type}` : ""}` : null,
  );
  return useMemo<Option[]>(() => (q.data?.content ?? []).map((d) => ({ value: d.id, label: `${d.documentName} (${d.documentType})` })), [q.data]);
}
export function useUserOptions(enabled = true) {
  const q = useFetch<{ content: { id: string; fullName: string; email: string }[] }>(enabled ? "/api/admin/users?size=200" : null);
  return useMemo<Option[]>(() => (q.data?.content ?? []).map((u) => ({ value: u.id, label: `${u.fullName} · ${u.email}` })), [q.data]);
}
