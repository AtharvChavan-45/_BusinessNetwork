"use client";

import { useSyncExternalStore } from "react";

const noopSubscribe = () => () => {};

/** True after hydration on the client; false during server render. */
export function useHydrated() {
  return useSyncExternalStore(noopSubscribe, () => true, () => false);
}

/**
 * Reads a query-string parameter without useSearchParams (keeps pages statically
 * renderable). Returns undefined during server render, null when absent.
 */
export function useQueryParam(name: string): string | null | undefined {
  return useSyncExternalStore(
    noopSubscribe,
    () => new URLSearchParams(window.location.search).get(name),
    () => undefined,
  );
}
