# Catálogo disponible durante una caída de PostgreSQL

`docker compose up -d --build` crea una réplica física PostgreSQL 17 en `postgres-replica`, con un volumen independiente `pgdata_replica`. El primer arranque copia la principal con `pg_basebackup`; los siguientes reutilizan los datos. No se modifica ni se borra el volumen principal existente. El usuario y contraseña de esta demo siguen siendo `uch`.

La réplica permanece en recuperación (`standby.signal`), recibe WAL por streaming y acepta exclusivamente lecturas. No hay promoción automática ni escrituras a la réplica.

`GET /api/articulos` mantiene su respuesta JSON de productos y añade `X-Catalog-Mode: primary` o `read-only`. Primero consulta la principal a través del Circuit Breaker y, ante un fallo o circuito abierto, consulta la réplica con una conexión independiente y tiempos de espera acotados. Si ambas bases fallan devuelve 503. Pedidos, stock y administración de productos continúan usando sólo la principal.

La interfaz indica el modo solo lectura y deshabilita confirmación y reintentos de pedidos. Consulta el catálogo cada 10 segundos para detectar caídas y recuperación. También se puede usar Actualizar. Si la caída sucede entre consultas, el servidor rechaza la compra y no la redirige a la réplica.

## Prueba manual

1. Ingresar a http://localhost:3000 y consultar el catálogo.
2. Ejecutar `docker compose stop postgres`.
3. Actualizar el catálogo: sigue disponible y aparece el aviso de solo lectura.
4. `docker compose exec postgres-replica psql -U uch -d uch -c "SHOW transaction_read_only"` debe mostrar `on`.
5. Ejecutar `docker compose start postgres`. Después de la recuperación del Circuit Breaker (10 segundos) y la siguiente consulta, vuelven a habilitarse las compras.

La réplica también está disponible localmente en localhost:5433 para inspección; la principal permanece en localhost:5432.

En PowerShell, ejecutar `powershell -NoProfile -ExecutionPolicy Bypass -File postgres/Test-CatalogFailover.ps1` desde la raíz del proyecto para comprobar replicación de un producto temporal, rechazo de escrituras, catálogo durante la caída, pedidos con 503, caída de ambas bases y recuperación. La prueba detiene temporalmente las bases y las vuelve a iniciar en `finally`, eliminando el producto temporal.

## Límites

La replicación es asíncrona: el catálogo puede mostrar precios o stock anteriores al último cambio confirmado. El volumen de la réplica debe haberse inicializado antes de la caída. Business debe estar iniciado: su arranque JPA necesita la principal para validar/inicializar el esquema.

La principal conserva al menos 256 MB de WAL para una réplica desconectada; una interrupción extensa con muchas escrituras puede requerir reconstruir únicamente el volumen de la réplica. No se eliminan datos automáticamente. Para producción conviene añadir archivado de WAL, monitoreo de retraso y credenciales dedicadas. Ambos contenedores están en la misma PC: esto cubre la caída de PostgreSQL principal, no una caída de toda la máquina.

Referencia: https://www.postgresql.org/docs/17/warm-standby.html
