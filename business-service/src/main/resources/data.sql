INSERT INTO products(id,name,price,stock,version) VALUES
(1,'Notebook',800.00,10,0),
(2,'Mouse',30.00,20,0),
(3,'Teclado',70.00,15,0)
ON CONFLICT (id) DO NOTHING;
SELECT setval(pg_get_serial_sequence('products','id'), GREATEST((SELECT COALESCE(MAX(id),1) FROM products),1));
