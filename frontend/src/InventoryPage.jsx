import React, { useEffect, useRef, useState } from 'react';
import { api } from './api.js';

const money = new Intl.NumberFormat('es-AR', { style: 'currency', currency: 'ARS' });

function StockRow({ product, disabled, onSave }) {
  const [stock, setStock] = useState(String(product.stock));
  return <tr>
    <td><strong>{product.name}</strong><small>Artículo #{product.id}</small></td>
    <td>{money.format(product.price)}</td>
    <td><span className="pill">{product.stock > 0 ? `${product.stock} unidades` : 'Sin stock'}</span></td>
    <td><form className="stock-form" onSubmit={e => { e.preventDefault(); onSave(product, stock); }}>
      <input aria-label={`Stock de ${product.name}`} type="number" min="0" max="2147483647" step="1" required value={stock} onChange={e => setStock(e.target.value)} disabled={disabled} />
      <button className="ghost" disabled={disabled || stock === '' || Number(stock) === product.stock}>Guardar stock</button>
    </form></td>
  </tr>;
}

export default function InventoryPage({ token, onUnauthorized }) {
  const [products, setProducts] = useState([]);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [writable, setWritable] = useState(false);
  const [notice, setNotice] = useState(null);
  const [name, setName] = useState('');
  const [price, setPrice] = useState('');
  const [stock, setStock] = useState('0');
  const lock = useRef(false);

  async function load() {
    setLoading(true);
    try {
      const response = await api('/api/articulos', { token });
      setProducts(response.data);
      setWritable(response.catalogMode === 'primary');
    } catch (error) {
      setWritable(false);
      setNotice({ type: 'error', text: 'No se pudo actualizar el catálogo. Intentá nuevamente.' });
      if (error.status === 401) onUnauthorized();
    } finally { setLoading(false); }
  }
  useEffect(() => { load(); }, [token]);

  async function mutate(action) {
    if (lock.current || !writable || loading) return;
    lock.current = true; setSaving(true); setNotice(null);
    try { await action(); }
    catch (error) {
      if (error.status === 401) onUnauthorized();
      if (error.status === 409) {
        await load();
        setNotice({ type: 'error', text: 'El artículo cambió durante la edición. Actualizamos los datos; revisá el stock y volvé a guardar.' });
      } else setNotice({ type: 'error', text: error.status === 403 ? 'Necesitás permisos de administrador.' : error.status === 503 ? 'El servicio no está disponible. No se pudo confirmar el cambio; actualizá el catálogo antes de reintentar.' : 'No se pudo guardar. Revisá los datos e intentá nuevamente.' });
    } finally { lock.current = false; setSaving(false); }
  }
  function create(e) {
    e.preventDefault();
    if (!name.trim() || !Number.isFinite(Number(price)) || price === '' || Number(price) < 0 || !/^\d+(\.\d{1,2})?$/.test(price) || !/^\d+$/.test(stock) || Number(stock) > 2147483647) {
      setNotice({ type: 'error', text: 'Ingresá un nombre, un precio válido y un stock entero no negativo.' }); return;
    }
    mutate(async () => {
      const { data } = await api('/api/articulos', { token, method: 'POST', body: { name: name.trim(), price: Number(price), stock: Number(stock) } });
      setProducts(current => [...current, data]); setName(''); setPrice(''); setStock('0');
      setNotice({ type: 'success', text: `Artículo «${data.name}» creado.` });
    });
  }
  function saveStock(product, value) {
    if (!/^\d+$/.test(value) || Number(value) > 2147483647) {
      setNotice({ type: 'error', text: 'El stock debe ser un número entero no negativo.' }); return;
    }
    mutate(async () => {
      const { data } = await api(`/api/articulos/${product.id}`, { token, method: 'PATCH', body: { stock: Number(value), version: product.version } });
      setProducts(current => current.map(p => p.id === data.id ? data : p));
      setNotice({ type: 'success', text: `Stock de «${data.name}» actualizado a ${data.stock} unidades.` });
    });
  }
  const disabled = loading || saving || !writable;
  return <main className="content inventory-page">
    <section className="hero"><div><p className="eyebrow">Administración</p><h1>Artículos y stock</h1><p>Agregá productos al catálogo y ajustá las unidades disponibles de cada artículo.</p></div><button className="ghost" onClick={load} disabled={loading || saving}>{loading ? 'Actualizando…' : 'Actualizar catálogo'}</button></section>
    {notice && <div className={`alert ${notice.type}`} role={notice.type === 'error' ? 'alert' : 'status'}>{notice.text}</div>}
    {!loading && !writable && <div className="alert error" role="alert">El catálogo no permite cambios en este momento. Actualizalo para volver a intentar.</div>}
    <section className="technical-card inventory-create"><h2>Agregar artículo</h2><form onSubmit={create}>
      <label>Nombre<input required maxLength={200} value={name} onChange={e => setName(e.target.value)} disabled={disabled} /></label>
      <label>Precio (ARS)<input type="number" min="0" max="9999999999.99" step="0.01" required value={price} onChange={e => setPrice(e.target.value)} disabled={disabled} /></label>
      <label>Stock inicial<input type="number" min="0" max="2147483647" step="1" required value={stock} onChange={e => setStock(e.target.value)} disabled={disabled} /></label>
      <button className="primary" disabled={disabled}>{saving ? 'Guardando…' : 'Agregar producto'}</button>
    </form></section>
    <section className="technical-card inventory-list"><div className="section-head"><div><h2>Productos del catálogo</h2><p className="muted small">El nuevo stock reemplaza la cantidad actual. Las compras pueden modificarla mientras editás.</p></div><span className="pill">{products.length} artículos</span></div>
      {loading && <p role="status">Cargando artículos…</p>}
      {!loading && !products.length && <p className="muted">Todavía no hay artículos. Agregá el primero desde el formulario.</p>}
      {products.length > 0 && <div className="inventory-table-wrap"><table><thead><tr><th>Artículo</th><th>Precio</th><th>Stock actual</th><th>Nuevo stock</th></tr></thead><tbody>{products.map(product => <StockRow key={`${product.id}:${product.version}`} product={product} disabled={disabled} onSave={saveStock} />)}</tbody></table></div>}
    </section>
  </main>;
}
