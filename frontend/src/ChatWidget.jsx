import React, { useEffect, useRef, useState } from 'react';
import { chatHistory, sendChat } from './chat-api.js';

const greeting = '¡Hola! 👋 Soy el asistente virtual de UCH-FyD. Puedo ayudarte a buscar productos, consultar precios, verificar stock y resolver dudas sobre el funcionamiento de la tienda. ¿En qué puedo ayudarte?';
const suggestions = [
  { label: 'Consultar productos', query: 'Mostrame los productos del catálogo con sus precios y stock actuales.' },
  { label: 'Buscar productos económicos', query: 'Mostrame los productos con stock ordenados de menor a mayor precio.' },
  { label: 'Consultar stock', query: 'Consultá el catálogo y mostrame cuántas unidades hay actualmente de cada producto.' },
  { label: '¿Cómo comprar?', query: '¿Cómo comprar?' },
];
const money = new Intl.NumberFormat('es-AR', { style: 'currency', currency: 'ARS' });

export default function ChatWidget({ token }) {
  const [open, setOpen] = useState(false);
  const [messages, setMessages] = useState([{ role: 'assistant', content: greeting, greeting: true }]);
  const [input, setInput] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const lock = useRef(false);
  const abort = useRef(null);
  const end = useRef(null);
  const field = useRef(null);
  const launcher = useRef(null);
  useEffect(() => () => abort.current?.abort(), []);
  useEffect(() => { if (open) end.current?.scrollIntoView({ behavior: 'smooth', block: 'nearest' }); }, [messages, busy, open]);
  useEffect(() => { if (open) field.current?.focus(); }, [open]);

  function close() { setOpen(false); launcher.current?.focus(); }
  async function send(text) {
    const message = text.trim();
    if (!message || message.length > 1000 || lock.current) return;
    lock.current = true; setBusy(true); setError(''); setInput('');
    const history = chatHistory(messages);
    setMessages(current => [...current, { role: 'user', content: message }]);
    const controller = new AbortController(); abort.current = controller;
    const timeout = setTimeout(() => controller.abort(), 65000);
    try {
      const data = await sendChat({ token, message, history, signal: controller.signal });
      setMessages(current => [...current, { role: 'assistant', content: data.answer, products: data.products, verifiedAt: data.verifiedAt }]);
    } catch (err) {
      setError(err.name === 'AbortError' ? 'Se agotó el tiempo de espera. Intentá nuevamente.' : err.message);
      setInput(message);
    } finally { clearTimeout(timeout); lock.current = false; setBusy(false); }
  }

  return <div className="chat-widget">
    {open && <section className="chat-window" role="dialog" aria-label="Asistente UCH-FyD" onKeyDown={e => { if (e.key === 'Escape') close(); }}>
      <header className="chat-header"><div><strong>✦ Asistente UCH-FyD</strong><small>Consultas de productos y ayuda</small></div><button className="ghost" onClick={close} aria-label="Cerrar conversación">✕</button></header>
      <div className="chat-messages" role="log" aria-live="polite" aria-relevant="additions">
        {messages.map((m, index) => <article key={index} className={`chat-message ${m.role}`}>
          <strong>{m.role === 'user' ? 'Vos' : 'Asistente'}</strong>
          <p>{m.content}</p>
          {m.products?.length > 0 && <ul className="chat-products">{m.products.map(p => <li key={p.id}><b>{p.name}</b><span>{money.format(p.price)} · Stock: {p.stock}</span></li>)}</ul>}
          {m.verifiedAt && <small>Consultado a las {new Date(m.verifiedAt).toLocaleTimeString('es-AR')}. Puede cambiar.</small>}
        </article>)}
        {busy && <p className="muted" role="status">Consultando al asistente…</p>}
        <div ref={end} />
      </div>
      <div className="chat-suggestions">{suggestions.map(({ label, query }) => <button key={label} className="ghost" disabled={busy} onClick={() => send(query)}>{label}</button>)}</div>
      {error && <div className="chat-error" role="alert">{error}</div>}
      <form className="chat-form" onSubmit={e => { e.preventDefault(); send(input); }}>
        <label className="chat-input-label" htmlFor="chat-input">Tu consulta</label>
        <input id="chat-input" ref={field} value={input} onChange={e => setInput(e.target.value)} maxLength={1000} placeholder="Escribí tu consulta…" autoComplete="off" />
        <button className="primary" disabled={busy || !input.trim()} type="submit" aria-label="Enviar consulta">Enviar</button>
      </form>
    </section>}
    <button ref={launcher} className="chat-launcher" onClick={() => open ? close() : setOpen(true)} aria-expanded={open} aria-label={open ? 'Cerrar asistente' : 'Abrir asistente virtual'}>✦ <span>Asistente</span></button>
  </div>;
}
