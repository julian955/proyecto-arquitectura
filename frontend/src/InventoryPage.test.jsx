import React from 'react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import InventoryPage from './InventoryPage.jsx';
import { api } from './api.js';
import { sessionRole } from './session-role.js';
vi.mock('./api.js', () => ({ api: vi.fn() }));
const product = { id: 1, name: 'Artículo existente', price: 100, stock: 5, version: 2 };
beforeEach(() => { vi.clearAllMocks(); api.mockResolvedValue({ data: [product], catalogMode: 'primary' }); });
afterEach(cleanup);
it('crea productos mediante el endpoint autorizado y actualiza la lista', async () => {
  render(<InventoryPage token="jwt-admin" onUnauthorized={vi.fn()} />);
  await screen.findByText('Artículo existente');
  api.mockResolvedValueOnce({ data: { id: 2, name: 'Producto nuevo', price: 150, stock: 10, version: 0 } });
  fireEvent.change(screen.getByLabelText('Nombre'), { target: { value: 'Producto nuevo' } });
  fireEvent.change(screen.getByLabelText('Precio (ARS)'), { target: { value: '150' } });
  fireEvent.change(screen.getByLabelText('Stock inicial'), { target: { value: '10' } });
  fireEvent.click(screen.getByRole('button', { name: 'Agregar producto' }));
  await screen.findByText('Producto nuevo');
  expect(api).toHaveBeenLastCalledWith('/api/articulos', { token: 'jwt-admin', method: 'POST', body: { name: 'Producto nuevo', price: 150, stock: 10 } });
});
it('actualiza stock enviando la versión para detectar modificaciones concurrentes', async () => {
  render(<InventoryPage token="jwt-admin" onUnauthorized={vi.fn()} />);
  const field = await screen.findByLabelText('Stock de Artículo existente');
  api.mockResolvedValueOnce({ data: { ...product, stock: 0, version: 3 } });
  fireEvent.change(field, { target: { value: '0' } });
  fireEvent.click(screen.getByRole('button', { name: 'Guardar stock' }));
  await screen.findByText('Sin stock');
  expect(api).toHaveBeenLastCalledWith('/api/articulos/1', { token: 'jwt-admin', method: 'PATCH', body: { stock: 0, version: 2 } });
});
it('recarga el catálogo y conserva un aviso cuando una compra cambió la versión', async () => {
  render(<InventoryPage token="jwt-admin" onUnauthorized={vi.fn()} />);
  const field = await screen.findByLabelText('Stock de Artículo existente');
  api.mockRejectedValueOnce(Object.assign(new Error(), { status: 409 }));
  api.mockResolvedValueOnce({ data: [{ ...product, stock: 4, version: 3 }], catalogMode: 'primary' });
  fireEvent.change(field, { target: { value: '8' } }); fireEvent.click(screen.getByRole('button', { name: 'Guardar stock' }));
  await waitFor(() => expect(screen.getByRole('alert').textContent).toContain('cambió durante la edición'));
  expect(screen.getByLabelText('Stock de Artículo existente').value).toBe('4');
});
it('deshabilita escrituras si el catálogo responde desde la réplica', async () => {
  api.mockResolvedValue({ data: [product], catalogMode: 'read-only' });
  render(<InventoryPage token="jwt-admin" onUnauthorized={vi.fn()} />);
  await screen.findByText('Artículo existente');
  expect(screen.getByRole('button', { name: 'Agregar producto' }).disabled).toBe(true);
  expect(screen.getByRole('button', { name: 'Guardar stock' }).disabled).toBe(true);
});
it('interpreta el rol solo para visibilidad y tolera tokens inválidos', () => {
  expect(sessionRole('bad')).toBe('');
  expect(sessionRole(`x.${btoa(JSON.stringify({ role: 'ADMIN' }))}.x`)).toBe('ADMIN');
  expect(sessionRole(`x.${btoa(JSON.stringify({ role: 'CLIENT' }))}.x`)).toBe('CLIENT');
});
