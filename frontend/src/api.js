export async function api(path, { token, method = 'GET', body, headers = {} } = {}) {
  const response = await fetch(path, {
    method,
    headers: {
      ...(body ? { 'Content-Type': 'application/json' } : {}),
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...headers,
    },
    body: body ? JSON.stringify(body) : undefined,
  });

  const traceId = response.headers.get('X-Trace-Id');
  const text = await response.text();
  let data = null;
  if (text) {
    try { data = JSON.parse(text); } catch { data = text; }
  }

  if (!response.ok) {
    const message = typeof data === 'object' && (data?.message || data?.error)
      ? (data.message || data.error)
      : typeof data === 'string' && data
        ? data
        : `HTTP ${response.status}`;
    const error = new Error(message);
    error.status = response.status;
    error.data = data;
    error.traceId = traceId;
    throw error;
  }

  return { data, traceId, status: response.status, catalogMode: response.headers.get('X-Catalog-Mode') };
}

