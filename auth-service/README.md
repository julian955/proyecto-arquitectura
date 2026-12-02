# Auth service (Node.js 22)

Servicio Express en el puerto 8081. Docker Compose mantiene el nombre `auth-service`, la URI de MongoDB y el secreto JWT existentes.

## Ejecución

Desde la raíz del proyecto: `docker compose up -d --build auth-service`.

Para desarrollo local: `npm ci`, `npm test`, `npm start`. Variables: `PORT` (8081), `MONGODB_URI` (mongodb://localhost:27017/uch_auth), `JWT_SECRET` (mínimo 32 bytes). El valor por defecto de JWT_SECRET coincide con el resto de los servicios.

## Contrato conservado

- `POST /usuarios`: email/password; devuelve id/email/status, con rol CLIENT y estado INACTIVE.
- `POST /sesiones`: email/password; devuelve token. Credenciales incorrectas o cuenta inactiva: 401.
- `PATCH /usuarios/:id/estado`: status y Bearer de ADMIN; devuelve id/status. Sin token: 401; sin rol ADMIN: 403; usuario inexistente: 404.
- `GET /actuator/health`: UP o DOWN (503) según MongoDB.
- `GET /actuator/info`: objeto vacío.

El Gateway antepone `/auth` a estas rutas. Los JWT conservan sub/role/email/iat/exp y vencen a los 600 segundos. El algoritmo HMAC se elige según la longitud del secreto, igual que JJWT (HS256/HS384/HS512).

Se utiliza la colección `uch_auth.users`, los mismos ObjectId y hashes BCrypt (incluido el prefijo $2a$ de Spring). No se borran ni se vuelven a crear las cuentas existentes. El administrador admin@uch.local / admin123 se inserta sólo si no existe.

Circuit Breaker authMongo: ventana de 4 llamadas, mínimo 2, umbral de fallos 50%, apertura de 10 segundos, una prueba de recuperación y timeout de 1 segundo. Se conserva el comportamiento anterior: los errores de credenciales cuentan como fallos; un email duplicado al registrarse pasa por el fallback 503. Los errores HTTP incluyen timestamp/status/error/path, como la respuesta predeterminada de Spring Boot.

Las trazas HTTP/Express/MongoDB se exportan por OpenTelemetry mediante las variables OTEL de Compose a Jaeger. Las métricas y los logs OTLP están desactivados.

`npm test` verifica contratos HTTP, BCrypt, claims JWT, registro/activación, permisos y apertura/recuperación/timeout del Circuit Breaker. No requiere una base de datos y usa un repositorio en memoria.
