import * as SecureStore from "expo-secure-store";

/**
 * API base URL. Set EXPO_PUBLIC_API_URL for devices:
 *  - iOS simulator: http://localhost:8080
 *  - Android emulator: http://10.0.2.2:8080
 *  - Physical phone: http://<your-mac-LAN-IP>:8080
 */
export const API_URL = (process.env.EXPO_PUBLIC_API_URL || "http://localhost:8080").replace(/\/$/, "");

const ACCESS = "fbn_access";
const REFRESH = "fbn_refresh";
let accessToken: string | null = null;
let onLogout: (() => void) | null = null;

export const tokenStore = {
  async load() {
    accessToken = await SecureStore.getItemAsync(ACCESS);
    return { access: accessToken, refresh: await SecureStore.getItemAsync(REFRESH) };
  },
  async save(access: string, refresh: string) {
    accessToken = access;
    await SecureStore.setItemAsync(ACCESS, access);
    await SecureStore.setItemAsync(REFRESH, refresh);
  },
  async clear() {
    accessToken = null;
    await SecureStore.deleteItemAsync(ACCESS);
    await SecureStore.deleteItemAsync(REFRESH);
  },
  refresh: () => SecureStore.getItemAsync(REFRESH),
};

export function setLogoutHandler(fn: () => void) {
  onLogout = fn;
}

export class ApiError extends Error {
  constructor(public status: number, message: string) {
    super(message);
  }
}

async function parseError(res: Response) {
  try {
    const body = await res.json();
    if (body.fieldErrors && Object.keys(body.fieldErrors).length) {
      return Object.entries(body.fieldErrors).map(([k, v]) => `${k}: ${v}`).join("; ");
    }
    return body.message || `${res.status}`;
  } catch {
    return `${res.status} ${res.statusText}`;
  }
}

let refreshing: Promise<boolean> | null = null;
async function tryRefresh(): Promise<boolean> {
  const rt = await tokenStore.refresh();
  if (!rt) return false;
  try {
    const res = await fetch(`${API_URL}/api/auth/refresh`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ refreshToken: rt }),
    });
    if (!res.ok) return false;
    const data = await res.json();
    await tokenStore.save(data.accessToken, data.refreshToken);
    return true;
  } catch {
    return false;
  }
}

export async function request<T>(method: string, path: string, body?: unknown, retried = false): Promise<T> {
  let res: Response;
  try {
    res = await fetch(`${API_URL}${path}`, {
      method,
      headers: {
        "Content-Type": "application/json",
        ...(accessToken ? { Authorization: `Bearer ${accessToken}` } : {}),
      },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  } catch {
    throw new ApiError(0, `Cannot reach the server at ${API_URL}. Check EXPO_PUBLIC_API_URL and that the backend is running.`);
  }
  if (res.status === 401 && !retried && !path.startsWith("/api/auth/login")) {
    refreshing = refreshing ?? tryRefresh().finally(() => (refreshing = null));
    if (await refreshing) return request<T>(method, path, body, true);
    await tokenStore.clear();
    onLogout?.();
  }
  if (!res.ok) throw new ApiError(res.status, await parseError(res));
  const text = await res.text();
  return (text ? JSON.parse(text) : null) as T;
}

export const api = {
  get: <T,>(p: string) => request<T>("GET", p),
  post: <T,>(p: string, b?: unknown) => request<T>("POST", p, b ?? {}),
  put: <T,>(p: string, b?: unknown) => request<T>("PUT", p, b ?? {}),
};

export type Page<T> = { content: T[]; totalElements: number };
export const errorText = (e: unknown) => (e instanceof Error ? e.message : String(e));
