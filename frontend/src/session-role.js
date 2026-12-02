// UI visibility only; every write is authorized independently by Business Service.
export function sessionRole(token) {
  try {
    const payload = token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/');
    return JSON.parse(atob(payload)).role || '';
  } catch { return ''; }
}
