import axios, { AxiosError, type AxiosRequestConfig } from "axios";

export const API_URL = (process.env.NEXT_PUBLIC_API_URL || "http://localhost:8080").replace(/\/$/, "");

const ACCESS = "fbn.access";
const REFRESH = "fbn.refresh";

export const tokens = {
  get access() {
    return typeof window === "undefined" ? null : window.localStorage.getItem(ACCESS);
  },
  get refresh() {
    return typeof window === "undefined" ? null : window.localStorage.getItem(REFRESH);
  },
  set(access: string, refresh: string) {
    window.localStorage.setItem(ACCESS, access);
    window.localStorage.setItem(REFRESH, refresh);
  },
  clear() {
    window.localStorage.removeItem(ACCESS);
    window.localStorage.removeItem(REFRESH);
  },
};

export const api = axios.create({ baseURL: API_URL, timeout: 30000 });

api.interceptors.request.use((config) => {
  const t = tokens.access;
  if (t) config.headers.Authorization = `Bearer ${t}`;
  return config;
});

let refreshing: Promise<string | null> | null = null;

async function refreshAccess(): Promise<string | null> {
  const rt = tokens.refresh;
  if (!rt) return null;
  try {
    const { data } = await axios.post(`${API_URL}/api/auth/refresh`, { refreshToken: rt });
    tokens.set(data.accessToken, data.refreshToken);
    return data.accessToken as string;
  } catch {
    tokens.clear();
    return null;
  }
}

api.interceptors.response.use(
  (r) => r,
  async (error: AxiosError) => {
    const original = error.config as (AxiosRequestConfig & { _retried?: boolean }) | undefined;
    const isAuthCall = original?.url?.includes("/api/auth/login") || original?.url?.includes("/api/auth/refresh");
    if (error.response?.status === 401 && original && !original._retried && !isAuthCall) {
      original._retried = true;
      refreshing = refreshing ?? refreshAccess().finally(() => (refreshing = null));
      const fresh = await refreshing;
      if (fresh) {
        original.headers = { ...(original.headers || {}), Authorization: `Bearer ${fresh}` };
        return api(original);
      }
      if (typeof window !== "undefined") window.dispatchEvent(new Event("fbn:logout"));
    }
    return Promise.reject(error);
  },
);

type ApiErrorBody = { message?: string; code?: string; fieldErrors?: Record<string, string> };

/** Human-readable message from an API error, including field validation errors. */
export function errorMessage(e: unknown): string {
  if (axios.isAxiosError(e)) {
    const body = e.response?.data as ApiErrorBody | undefined;
    if (body?.fieldErrors && Object.keys(body.fieldErrors).length) {
      return Object.entries(body.fieldErrors)
        .map(([k, v]) => `${k}: ${v}`)
        .join("; ");
    }
    if (body?.message) return body.message;
    if (!e.response) return `Cannot reach the API at ${API_URL}. Is the backend running?`;
    return `${e.response.status} ${e.response.statusText}`;
  }
  return e instanceof Error ? e.message : String(e);
}

/** Downloads a protected file (PDF/CSV) using the bearer token. */
export async function download(path: string, fallbackName = "download") {
  const res = await api.get(path, { responseType: "blob" });
  const cd = (res.headers["content-disposition"] as string | undefined) || "";
  const match = /filename\*?=(?:UTF-8'')?"?([^";]+)"?/i.exec(cd);
  const name = match ? decodeURIComponent(match[1]) : fallbackName;
  const url = URL.createObjectURL(res.data as Blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = name;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

export type Page<T> = { content: T[]; page: number; size: number; totalElements: number; totalPages: number };
