import { useCallback, useEffect, useState } from "react";
import { api, errorText } from "./api";

type Result<T> = { key: string; data: T | null; error: string | null };

/**
 * Loads a GET endpoint; `reload` refetches (also used for pull-to-refresh).
 * `loading` is derived (the finished request's key differs from the current one), so the
 * effect only sets state from the async callback.
 */
export function useApi<T>(path: string | null) {
  const [tick, setTick] = useState(0);
  const [res, setRes] = useState<Result<T>>({ key: "", data: null, error: null });
  const key = path ? `${path}#${tick}` : "";

  useEffect(() => {
    if (!path) return;
    let live = true;
    api.get<T>(path).then(
      (data) => live && setRes({ key, data, error: null }),
      (e) => live && setRes((r) => ({ key, data: r.data, error: errorText(e) })),
    );
    return () => {
      live = false;
    };
  }, [path, key]);

  const reload = useCallback(() => setTick((t) => t + 1), []);
  return { data: res.data, error: res.error, loading: !!path && res.key !== key, reload };
}
