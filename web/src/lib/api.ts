const API_BASE = '/api/v1';

export function getToken(): string | null {
  return localStorage.getItem('onyx_access_token');
}

export function setTokens(access: string, refresh?: string) {
  localStorage.setItem('onyx_access_token', access);
  if (refresh) localStorage.setItem('onyx_refresh_token', refresh);
}

export function clearTokens() {
  localStorage.removeItem('onyx_access_token');
  localStorage.removeItem('onyx_refresh_token');
  localStorage.removeItem('onyx_user');
}

export function getDeviceUuid(): string {
  let id = localStorage.getItem('onyx_device_uuid');
  if (!id) {
    id = 'web-' + Math.random().toString(36).slice(2) + '-' + Date.now().toString(36);
    localStorage.setItem('onyx_device_uuid', id);
  }
  return id;
}

export async function api<T = any>(
  path: string,
  opts: RequestInit = {},
  auth = true,
): Promise<T> {
  const headers: Record<string, string> = {
    ...(opts.headers as Record<string, string> | undefined),
  };
  if (!(opts.body instanceof FormData) && !headers['Content-Type']) {
    headers['Content-Type'] = 'application/json';
  }
  if (auth) {
    const token = getToken();
    if (token) headers['Authorization'] = `Bearer ${token}`;
  }
  headers['X-Device-Uuid'] = getDeviceUuid();

  const res = await fetch(`${API_BASE}${path}`, { ...opts, headers });
  if (res.status === 401 && auth) {
    clearTokens();
  }
  if (!res.ok) {
    let msg = `خطای سرور (${res.status})`;
    try {
      const data = await res.json();
      msg = data.detail || msg;
    } catch {
      /* ignore */
    }
    throw new Error(msg);
  }
  const ct = res.headers.get('content-type') || '';
  if (ct.includes('application/json')) return (await res.json()) as T;
  return (await res.blob()) as unknown as T;
}

export function fmtToman(value: number | string | undefined | null): string {
  const n = Number(value || 0);
  return `${Math.round(n).toLocaleString('fa-IR')} تومان`;
}

export function fmtNum(value: number | string | undefined | null): string {
  return Number(value || 0).toLocaleString('fa-IR');
}
