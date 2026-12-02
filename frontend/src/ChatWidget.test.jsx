import React from 'react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import ChatWidget from './ChatWidget.jsx';
import { chatHistory } from './chat-api.js';

beforeEach(() => {
  Element.prototype.scrollIntoView = vi.fn();
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, json: async () => ({ answer: 'Producto real verificado', products: [{ id: 1, name: 'Producto real', price: 100, stock: 3 }], verifiedAt: '2026-12-01T12:00:00Z' }) }));
});
afterEach(() => { cleanup(); vi.unstubAllGlobals(); });

describe('Asistente integrado', () => {
  it('abre, cierra y conserva el historial visual al volver a abrir', async () => {
    render(<ChatWidget token="jwt-test" />);
    expect(screen.queryByRole('dialog')).toBeNull();
    fireEvent.click(screen.getByRole('button', { name: 'Abrir asistente virtual' }));
    fireEvent.change(screen.getByLabelText('Tu consulta'), { target: { value: 'Precio actual' } });
    fireEvent.click(screen.getByRole('button', { name: 'Enviar consulta' }));
    await screen.findByText('Producto real verificado');
    fireEvent.click(screen.getByRole('button', { name: 'Cerrar conversación' }));
    expect(screen.queryByRole('dialog')).toBeNull();
    fireEvent.click(screen.getByRole('button', { name: 'Abrir asistente virtual' }));
    expect(screen.getByText('Precio actual')).toBeTruthy();
    expect(screen.getByText('Producto real verificado')).toBeTruthy();
  });
  it('envía sugerencias al gateway con JWT y evita envíos duplicados', async () => {
    let resolve;
    fetch.mockReturnValue(new Promise(r => { resolve = r; }));
    render(<ChatWidget token="jwt-test" />);
    fireEvent.click(screen.getByRole('button', { name: 'Abrir asistente virtual' }));
    fireEvent.click(screen.getByRole('button', { name: 'Consultar productos' }));
    fireEvent.click(screen.getByRole('button', { name: 'Consultar productos' }));
    expect(fetch).toHaveBeenCalledTimes(1);
    const [path, options] = fetch.mock.calls[0];
    expect(path).toBe('/api/ai/chat'); expect(options.headers.Authorization).toBe('Bearer jwt-test');
    expect(JSON.parse(options.body)).toEqual({ message: 'Mostrame los productos del catálogo con sus precios y stock actuales.', history: [] });
    resolve({ ok: true, json: async () => ({ answer: 'Datos verificados', products: [] }) });
    await screen.findByText('Datos verificados');
    fireEvent.click(screen.getByRole('button', { name: 'Consultar stock' }));
    await waitFor(() => expect(fetch).toHaveBeenCalledTimes(2));
    expect(JSON.parse(fetch.mock.calls[1][1].body).history).toHaveLength(2);
    expect(JSON.parse(fetch.mock.calls[1][1].body).message).toBe('Consultá el catálogo y mostrame cuántas unidades hay actualmente de cada producto.');
  });
  it('muestra errores controlados sin desmontar la tienda', async () => {
    fetch.mockResolvedValue({ ok: false, status: 503, json: async () => ({ message: 'Proveedor temporalmente no disponible' }) });
    render(<><p>Tienda disponible</p><ChatWidget token="jwt-test" /></>);
    fireEvent.click(screen.getByRole('button', { name: 'Abrir asistente virtual' }));
    fireEvent.click(screen.getByRole('button', { name: '¿Cómo comprar?' }));
    await screen.findByRole('alert');
    expect(screen.getByRole('alert').textContent).toContain('Proveedor temporalmente no disponible');
    expect(screen.getByText('Tienda disponible')).toBeTruthy();
    expect(screen.getByLabelText('Tu consulta').value).toBe('¿Cómo comprar?');
  });
  it('limita el historial y solo envía roles admitidos sin datos estructurados', () => {
    const history = chatHistory(Array.from({ length: 10 }, (_, i) => ({ role: i % 2 ? 'assistant' : 'user', content: 'x'.repeat(1500), products: [{ private: true }] })));
    expect(history).toHaveLength(5);
    expect(history.every(m => m.content.length === 1000 && !m.products)).toBe(true);
  });
});
