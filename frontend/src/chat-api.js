export function chatHistory(messages) {
  const history = [];
  let chars = 0;
  for (const message of messages.filter(m => !m.greeting).slice(-6).reverse()) {
    const content = message.content.slice(0, 1000);
    if (chars + content.length > 5000) break;
    history.unshift({ role: message.role, content });
    chars += content.length;
  }
  return history;
}

export async function sendChat({ token, message, history, signal }) {
  const response = await fetch('/api/ai/chat', {
    method: 'POST', signal,
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
    body: JSON.stringify({ message, history }),
  });
  const data = await response.json().catch(() => null);
  if (!response.ok) throw new Error(response.status === 401 ? 'Tu sesión venció. Iniciá sesión nuevamente.' :
    data?.message || 'El asistente no está disponible. Intentá nuevamente.');
  if (typeof data?.answer !== 'string' || !Array.isArray(data.products)) throw new Error('No se pudo leer la respuesta del asistente.');
  return data;
}
