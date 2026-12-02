import React, { useEffect, useMemo, useState } from 'react';
import { createRoot } from 'react-dom/client';
import './styles.css';
import ChatWidget from './ChatWidget.jsx';
import InventoryPage from './InventoryPage.jsx';
import { api } from './api.js';
import { sessionRole } from './session-role.js';

const money = new Intl.NumberFormat('es-AR', { style: 'currency', currency: 'ARS' });
const demoMode = import.meta.env.VITE_DEMO_MODE !== 'false';

function Login({ onLogin }) {
  const [email, setEmail] = useState(demoMode ? 'admin@uch.local' : '');
  const [password, setPassword] = useState(demoMode ? 'admin123' : '');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  async function submit(e) {
    e.preventDefault();
    setLoading(true);
    setError('');
    try {
      const { data, traceId } = await api('/auth/sesiones', {
        method: 'POST',
        body: { email, password },
      });
      onLogin(data.token, { email, traceId });
    } catch (err) {
      setError(err.status === 401 ? 'Credenciales inválidas o usuario inactivo.' : err.message);
    } finally {
      setLoading(false);
    }
  }

  return (
    <main className="login-shell">
      <section className="login-card">
        <div className="brand-mark">UCH</div>
        <p className="eyebrow">{demoMode ? 'Arquitectura de Sistemas · TP3' : 'Iniciá sesión'}</p>
        <h1>{demoMode ? 'Demo SOA' : 'UCH-Store'}</h1>
        <p className="muted">{demoMode ? 'Frontend → API Gateway → servicios → persistencia' : 'Tu catálogo y tus compras en un solo lugar.'}</p>
        <form onSubmit={submit}>
          <label>Email<input value={email} onChange={(e) => setEmail(e.target.value)} type="email" required /></label>
          <label>Contraseña<input value={password} onChange={(e) => setPassword(e.target.value)} type="password" required /></label>
          {error && <div className="alert error">{error}</div>}
          <button className="primary full" disabled={loading}>{loading ? 'Ingresando…' : 'Ingresar'}</button>
        </form>
        {demoMode && <div className="demo-box">
          <strong>Usuario demo</strong>
          <span>admin@uch.local</span>
          <span>admin123</span>
        </div>}
      </section>
    </main>
  );
}

function ProductCard({ product, quantity, onChange }) {
  return (
    <article className="product-card">
      <div className="product-top">
        <span className="pill">Stock {product.stock}</span>
        <span className="version">v{product.version}</span>
      </div>
      <h3>{product.name}</h3>
      <p className="price">{money.format(product.price)}</p>
      <div className="stepper">
        <button onClick={() => onChange(Math.max(0, quantity - 1))} disabled={quantity === 0}>−</button>
        <span>{quantity}</span>
        <button onClick={() => onChange(quantity + 1)}>
          +
        </button>
      </div>
    </article>
  );
}

function App() {
  const inventoryRoute = window.location.pathname.replace(/\/$/, '') === '/admin/articulos';
  const [token, setToken] = useState(() => sessionStorage.getItem('uch_token') || '');
  const [session, setSession] = useState(() => JSON.parse(sessionStorage.getItem('uch_session') || '{}'));
  const [products, setProducts] = useState([]);
  const [catalogReadOnly, setCatalogReadOnly] = useState(false);
  const [catalogAvailable, setCatalogAvailable] = useState(false);
  const [cart, setCart] = useState({});
  const [loading, setLoading] = useState(false);
  const [lastOrder, setLastOrder] = useState(null);
  const [lastTrace, setLastTrace] = useState('');
  const [notice, setNotice] = useState(null);
  const [idemKey, setIdemKey] = useState(() => crypto.randomUUID());
  const [lastOrderKey, setLastOrderKey] = useState(null);

  const items = useMemo(() => products
    .filter((p) => (cart[p.id] || 0) > 0)
    .map((p) => ({ productId: p.id, quantity: cart[p.id] })), [products, cart]);

  const total = useMemo(() => products.reduce((sum, p) => sum + Number(p.price) * (cart[p.id] || 0), 0), [products, cart]);

  async function loadProducts(currentToken = token, updateTrace = true, background = false) {
    if (!currentToken) return;
    if (!background) setLoading(true);
    try {
      const { data, traceId, catalogMode } = await api('/api/articulos', { token: currentToken });
      setProducts(data);
      setCatalogReadOnly(catalogMode === 'read-only');
      setCatalogAvailable(true);
      if (traceId && updateTrace) setLastTrace(traceId);
    } catch (err) {
      setCatalogAvailable(false);
      if (err.status === 401) logout();
      else setNotice({ type: 'error', text: `No se pudo cargar el catálogo: ${err.message}` });
    } finally {
      if (!background) setLoading(false);
    }
  }

  useEffect(() => {
    if (!token || inventoryRoute) return;
    loadProducts();
    const interval = setInterval(() => loadProducts(token, false, true), 10000);
    return () => clearInterval(interval);
  }, [token, inventoryRoute]);

  function login(newToken, meta) {
    sessionStorage.setItem('uch_token', newToken);
    sessionStorage.setItem('uch_session', JSON.stringify(meta));
    setToken(newToken);
    setSession(meta);
    if (meta.traceId) setLastTrace(meta.traceId);
  }

  function logout() {
    sessionStorage.clear();
    setToken('');
    setSession({});
    setProducts([]);
    setCatalogReadOnly(false);
    setCatalogAvailable(false);
    setCart({});
    setLastOrder(null);
    setLastOrderKey(null);
    setIdemKey(crypto.randomUUID());
  }

  async function createOrder() {
    if (!items.length || catalogReadOnly || !catalogAvailable) return;
    setLoading(true);
    setNotice(null);
    try {
      const { data, traceId } = await api('/api/pedidos', {
        token,
        method: 'POST',
        headers: { 'Idempotency-Key': idemKey },
        body: { items },
      });
      setLastOrder(data);
      setLastOrderKey(idemKey);
      setIdemKey(crypto.randomUUID());
      setLastTrace(traceId || '');
      setNotice({ type: 'success', text: 'Pedido confirmado. Si repetís con la misma clave, no se vuelve a descontar stock.' });
      setCart({});
      await loadProducts(token, false);
    } catch (err) {
      const label = err.status === 409 ? 'STOCK_INSUFICIENTE' : err.status === 503 ? 'SERVICIO_NO_DISPONIBLE / Circuit Breaker' : err.message;
      setNotice({ type: 'error', text: label });
      if (err.traceId) setLastTrace(err.traceId);
    } finally {
      setLoading(false);
    }
  }

  async function repeatLastOrder() {
    if (!lastOrder || !lastOrderKey || catalogReadOnly || !catalogAvailable) return;
    setLoading(true);
    setNotice(null);
    try {
      const replayItems = lastOrder.items.map((i) => ({ productId: i.productId, quantity: i.quantity }));
      const { data, traceId } = await api('/api/pedidos', {
        token,
        method: 'POST',
        headers: { 'Idempotency-Key': lastOrderKey },
        body: { items: replayItems },
      });
      setLastOrder(data);
      setLastTrace(traceId || '');
      setNotice({ type: 'replay', text: 'Reintento idempotente: se devolvió el mismo pedido sin un nuevo descuento.' });
      await loadProducts(token, false);
    } catch (err) {
      setNotice({ type: 'error', text: err.message });
    } finally {
      setLoading(false);
    }
  }

  if (!token) return <Login onLogin={login} />;
  const admin = sessionRole(token) === 'ADMIN';

  return (
    <div className="app-shell">
      <header className="topbar">
        <div><span className="brand-inline">UCH-Store</span></div>
        <div className="header-actions"><span className="user-chip">{session.email || 'Sesión activa'}</span><button className="ghost" onClick={logout}>Salir</button></div>
      </header>
      <nav className="app-nav" aria-label="Navegación principal"><a href="/" aria-current={!inventoryRoute ? 'page' : undefined}>Tienda</a>{admin && <a href="/admin/articulos" aria-current={inventoryRoute ? 'page' : undefined}>Artículos y stock</a>}</nav>

      {inventoryRoute ? (admin ? <InventoryPage token={token} onUnauthorized={logout} /> : <main className="content"><h1>Acceso restringido</h1><p>Necesitás una cuenta de administrador para gestionar los artículos y el stock.</p><a className="jaeger-link" href="/">Volver a la tienda</a></main>) : <main className="content">
        <section className="hero">
          <div>
            <p className="eyebrow">{demoMode ? 'Implementación local con Docker' : 'Tienda online'}</p>
            <h1>Catálogo y creación de pedidos</h1>
            <p>{demoMode ? 'Esta pantalla consume únicamente el API Gateway. La compra atraviesa Business Service, Idempotency Component, Circuit Breaker y PostgreSQL.' : 'Elegí los productos del catálogo y confirmá tu pedido. Podés consultar precios y disponibilidad con el asistente.'}</p>
          </div>
          {demoMode && <a className="jaeger-link" href="http://localhost:16686" target="_blank" rel="noreferrer">Abrir Jaeger ↗</a>}
        </section>

        {notice && <div className={`alert ${notice.type}`}>{notice.text}</div>}
        {catalogReadOnly && <div className="alert replay" role="status">Catálogo en modo solo lectura. Podés ver los productos, pero las compras están temporalmente deshabilitadas. Los precios y el stock pueden estar desactualizados.</div>}

        <section className="grid-layout">
          <div>
            <div className="section-head"><div><p className="eyebrow">Business Service · Catálogo</p><h2>Productos</h2></div><button className="ghost" onClick={() => loadProducts()} disabled={loading}>Actualizar</button></div>
            <div className="products-grid">
              {products.map((p) => <ProductCard key={p.id} product={p} quantity={cart[p.id] || 0} onChange={(q) => setCart((c) => ({ ...c, [p.id]: q }))} />)}
            </div>
          </div>

          <aside className="order-panel">
            <p className="eyebrow">Business Service · Pedidos</p>
            <h2>Nuevo pedido</h2>
            <div className="idem-box"><span>Idempotency-Key</span><code>{idemKey}</code></div>
            <div className="cart-list">
              {!items.length && <p className="muted">Seleccioná cantidades del catálogo.</p>}
              {items.map((item) => {
                const p = products.find((x) => x.id === item.productId);
                return <div className="cart-row" key={item.productId}><span>{p.name} × {item.quantity}</span><strong>{money.format(Number(p.price) * item.quantity)}</strong></div>;
              })}
            </div>
            <div className="total"><span>Total</span><strong>{money.format(total)}</strong></div>
            <button className="primary full" onClick={createOrder} disabled={!items.length || loading || catalogReadOnly || !catalogAvailable}>{loading ? 'Procesando…' : 'Confirmar pedido'}</button>
          </aside>
        </section>

        {demoMode && <section className="technical-grid">
          <article className="technical-card">
            <p className="eyebrow">Trazabilidad</p><h3>Último Trace ID</h3>
            <code className="trace-code">{lastTrace || 'Se mostrará después de una petición.'}</code>
            <p className="muted small">Buscalo en Jaeger para seguir Gateway → Business → persistencia.</p>
          </article>
          <article className="technical-card">
            <p className="eyebrow">Idempotencia</p><h3>Repetir último pedido</h3>
            <p className="muted small">Reenvía el mismo pedido con la misma clave y permite demostrar que no hay un segundo descuento.</p>
            <button className="ghost full" disabled={!lastOrder || loading || catalogReadOnly || !catalogAvailable} onClick={repeatLastOrder}>Reintentar con la misma clave</button>
          </article>
          <article className="technical-card">
            <p className="eyebrow">Circuit Breaker</p><h3>Prueba de falla</h3>
            <p className="muted small">En otra terminal: <code>docker compose stop postgres</code>. El catálogo seguirá disponible en modo solo lectura y las compras quedarán deshabilitadas.</p>
          </article>
        </section>}

        {lastOrder && <section className="result-card">
          <div><p className="eyebrow">Pedido confirmado</p><h2>#{lastOrder.orderId}</h2></div>
          <div className="result-total"><span>Total</span><strong>{money.format(lastOrder.total)}</strong></div>
          <div className="result-items">{lastOrder.items.map((i) => <span key={i.productId}>{i.name} × {i.quantity}</span>)}</div>
        </section>}
      </main>}
      <ChatWidget key={token} token={token} />
    </div>
  );
}

createRoot(document.getElementById('root')).render(<App />);
