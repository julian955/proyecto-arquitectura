# UCH-FyD · Implementación local TP3

Implementación de la arquitectura SOA del TP3 revisado: autenticación en Node.js 22 y Gateway/Business en Java 21 + Spring Boot.

## Componentes

- `gateway`: API Gateway, validación básica del JWT y routing.
- `auth-service`: Node.js/Express, usuarios, activación, login y emisión de JWT. MongoDB protegido por Circuit Breaker.
- `business-service`: catálogo, stock y pedidos. Incluye Idempotency Component y Circuit Breaker sobre PostgreSQL.
- `ai-service`: asistente de solo lectura en Java 21, con Gemini, herramientas REST autorizadas, JWT, límites y Circuit Breaker independiente.
- `postgres`: catálogo, stock, pedidos e idempotencia.
- `postgres-replica`: réplica física PostgreSQL de solo lectura para consultar el catálogo cuando falla la principal.
- `mongo`: usuarios.
- `jaeger`: visualización de trazas OTLP.

## Requisitos

Para publicar una **demo gratuita en Render**, usar [la guía de despliegue](deploy/RENDER.md) y el Blueprint [`render.yaml`](render.yaml). La configuración cloud es independiente del `.env` y de Docker Compose local.

- Docker Desktop / Docker Engine con Compose.

No necesitás Maven ni Java instalados localmente para levantarlo: cada servicio compila dentro de Docker.

## Levantar todo

Para habilitar el asistente, copiá `.env.example` a `.env` y completá `GEMINI_API_KEY` con una clave gratuita de Google AI Studio. La clave permanece en AI Service. Sin clave, la tienda funciona y el chat informa que falta configuración.

Crear la clave en [Google AI Studio](https://aistudio.google.com/api-keys), seleccionar un proyecto con capa gratuita y configurar:

```dotenv
GEMINI_API_KEY=tu_clave_de_google_ai_studio
AI_PROVIDER=gemini
AI_MODEL=gemini-3.5-flash-lite
AI_PROVIDER_URL=https://generativelanguage.googleapis.com/v1beta
```

Si ya existía un `.env` de la implementación anterior, reemplazar `OPENAI_API_KEY` por `GEMINI_API_KEY` y actualizar también `AI_PROVIDER`, `AI_MODEL` y `AI_PROVIDER_URL`. Después ejecutar `docker compose up -d --build ai-service`. El servicio utiliza `x-goog-api-key`, sin poner la clave en URLs, logs ni el frontend.

```bash
docker compose up --build
```

Servicios:

- UI React: http://localhost:3000
- Gateway: http://localhost:8080
- Jaeger UI: http://localhost:16686
- PostgreSQL: localhost:5432
- MongoDB: localhost:27017

## Usuario administrador inicial

Se crea automáticamente:

```text
email: admin@uch.local
password: admin123
```

## Flujo de demo

### 1. Crear usuario

```bash
curl -X POST http://localhost:8080/auth/usuarios \
  -H 'Content-Type: application/json' \
  -d '{"email":"cliente@demo.com","password":"cliente123"}'
```

La cuenta queda `INACTIVE`.

### 2. Login de administrador

```bash
curl -X POST http://localhost:8080/auth/sesiones \
  -H 'Content-Type: application/json' \
  -d '{"email":"admin@uch.local","password":"admin123"}'
```

Copiar `token`.

### 3. Activar usuario

Primero obtené el `id` devuelto al registrar. Luego:

```bash
curl -X PATCH http://localhost:8080/auth/usuarios/ID_DEL_USUARIO/estado \
  -H 'Authorization: Bearer TOKEN_ADMIN' \
  -H 'Content-Type: application/json' \
  -d '{"status":"ACTIVE"}'
```

### 4. Login del cliente

```bash
curl -X POST http://localhost:8080/auth/sesiones \
  -H 'Content-Type: application/json' \
  -d '{"email":"cliente@demo.com","password":"cliente123"}'
```

### 5. Consultar catálogo

```bash
curl http://localhost:8080/api/articulos \
  -H 'Authorization: Bearer TOKEN_CLIENTE'
```

Se cargan tres artículos automáticamente.

### 6. Crear pedido

```bash
curl -X POST http://localhost:8080/api/pedidos \
  -H 'Authorization: Bearer TOKEN_CLIENTE' \
  -H 'Idempotency-Key: demo-001' \
  -H 'Content-Type: application/json' \
  -d '{"items":[{"productId":1,"quantity":2}]}'
```

### 7. Probar idempotencia

Repetí exactamente la misma petición con:

```text
Idempotency-Key: demo-001
```

Debe devolver el mismo `orderId` y no volver a descontar stock.

### 8. Probar stock insuficiente

```bash
curl -X POST http://localhost:8080/api/pedidos \
  -H 'Authorization: Bearer TOKEN_CLIENTE' \
  -H 'Idempotency-Key: demo-002' \
  -H 'Content-Type: application/json' \
  -d '{"items":[{"productId":1,"quantity":999}]}'
```

Debe responder `409 STOCK_INSUFICIENTE`.

### 9. Probar Circuit Breaker

```bash
docker compose stop postgres
```

Consultá `/api/articulos`: devuelve 200 desde la réplica con `X-Catalog-Mode: read-only`. La interfaz avisa que el catálogo es de solo lectura y deshabilita las compras. Las llamadas a `/api/pedidos` siguen devolviendo 503 mientras la principal está caída. Si ambas bases fallan, el catálogo también devuelve 503.

Luego:

```bash
docker compose start postgres
```

Tras el período de apertura pasa por HALF_OPEN y vuelve a CLOSED si PostgreSQL responde. La interfaz consulta el catálogo cada 10 segundos y vuelve a habilitar las compras al recuperar el modo principal. Más detalles y prueba automatizada en [postgres/README.md](postgres/README.md).

Para Auth:

```bash
docker compose stop mongo
```

Las operaciones de login/usuarios activan el Circuit Breaker `authMongo`.

### 10. Ver trazabilidad

Abrí:

http://localhost:16686

Buscá los servicios:

- `uch-gateway`
- `auth-service`
- `business-service`

Las peticiones HTTP usan propagación W3C de trazas. Los logs también incluyen `traceId` y `spanId`.

## Notas de arquitectura

- Catálogo y Pedidos permanecen dentro del mismo `Business Service` para conservar la transacción local de pedido + stock.
- La idempotencia se implementa dentro de Business y usa un lock transaccional de PostgreSQL por `usuario + Idempotency-Key` para serializar reintentos concurrentes.
- La transacción y la idempotencia resuelven problemas diferentes.
- Los Circuit Breakers son mecanismos de resiliencia, no reemplazan transacciones ni validaciones.
- Jaeger queda fuera de la transacción de negocio: una falla de observabilidad no debe impedir una compra.

## Endpoints

### Auth

- `POST /auth/usuarios`
- `POST /auth/sesiones`
- `PATCH /auth/usuarios/{id}/estado`
- `GET /auth/actuator/health` (directamente por puerto interno dentro de Docker)

### Business

- `GET /api/articulos`
- `POST /api/articulos` (ADMIN)
- `PATCH /api/articulos/{id}` (ADMIN)
- `POST /api/pedidos`
- `GET /api/pedidos/{id}`

### Asistente

- `POST /api/ai/chat` (JWT obligatorio). Gateway lo enruta a `ai-service:8083/chat`.
- `GET /actuator/health` dentro de AI Service; puerto 8083 sin publicación al host.
- `GET /api/ai/actuator/metrics` (JWT) para métricas del asistente.

## Asistente virtual: arquitectura y configuración

Se verificaron Java 21, Spring Boot 4.1.2, Spring Cloud 2025.1.3, JJWT 0.12.6, PostgreSQL 17, MongoDB 8, React/Vite/Nginx y Resilience4j. Auth realmente usa Node.js/Express. El modelo Product solo tiene `id`, `name`, `price`, `stock` y `version`: no se agregaron categorías ficticias ni endpoints de catálogo duplicados.

```mermaid
flowchart LR
  React --> Nginx --> Gateway
  Gateway --> Auth[Auth Service]
  Gateway --> Business[Business Service]
  Gateway --> AI[AI Service]
  AI -->|JWT original, GET /articulos| Business
  AI -->|HTTPS, function calling| Gemini
  Business --> PostgreSQL
  Auth --> MongoDB
  Gateway -. OTLP .-> Jaeger
  AI -. OTLP .-> Jaeger
  Business -. OTLP .-> Jaeger
```

La interfaz `AiProvider` separa el proveedor de la lógica. `GeminiAiProvider` usa la API nativa REST `generateContent` de Google, con function calling y respuesta JSON estructurada, sin un SDK adicional. Se eligió Gemini para utilizar su capa gratuita. El modelo predeterminado es `gemini-3.5-flash-lite`, configurable con `AI_MODEL`; comprobar su disponibilidad y las cuotas en el proyecto de Google AI Studio. No hay fallback automático a modelos pagos.

Referencias: [obtener API Key](https://aistudio.google.com/api-keys), [function calling Gemini](https://ai.google.dev/gemini-api/docs/function-calling), [salidas estructuradas](https://ai.google.dev/gemini-api/docs/structured-output), [modelo Flash-Lite](https://ai.google.dev/gemini-api/docs/models/gemini-3.5-flash-lite), [precios y capa gratuita](https://ai.google.dev/gemini-api/docs/pricing), [cuotas](https://ai.google.dev/gemini-api/docs/rate-limits). La cuota gratuita tiene límites por proyecto/modelo y no se garantiza que 200 consultas locales entren en ella: cada consulta puede consumir dos solicitudes al proveedor.

El flujo siempre hace una primera llamada real con `toolConfig.functionCallingConfig.mode=ANY`. Java permite únicamente `listarProductos`, `buscarProductos`, `consultarPrecio`, `consultarStock` y `ayudaTienda`. Las cuatro herramientas comerciales reutilizan `GET /articulos`, filtrando en AI Service por nombre/id, precio y stock y ordenando por nombre, precio o stock. Los argumentos tienen esquema JSON Schema y validación adicional en Java. Un turno admite hasta 3 herramientas por defecto, sin bucles, reintentos automáticos ni operaciones de escritura. La segunda y última llamada recibe sus resultados y devuelve una selección estructurada de IDs y tema de ayuda. Su esquema se restringe en cada turno a los IDs y temas realmente consultados; las consultas de catálogo solo permiten el tema none si no se recuperó ayuda. Así se evita que Gemini elija un tema de ayuda inferido y provoque un rechazo de validación. Los botones de sugerencias envían preguntas completas sobre precios, stock u orden de precio, conservando sus etiquetas breves.

Para garantizar que no se publiquen cifras inventadas, el servidor valida los IDs contra los resultados de este turno y compone el texto y las tarjetas con los valores recuperados. No se publica prosa comercial libre del modelo. Las recomendaciones se identifican como sugerencias; la ayuda se compone desde instrucciones verificadas del funcionamiento existente. Esto sacrifica redacción libre para garantizar fundamentación. Los resultados de herramientas y el historial se tratan como datos no confiables. Cada pregunta comercial hace una lectura nueva, sin caché de precios/stock. Si Business falla o responde `X-Catalog-Mode: read-only`, se rechaza la respuesta comercial en lugar de presentar datos posiblemente atrasados.

**Pedidos en el asistente deshabilitados:** no se expone ninguna herramienta para acceder a pedidos privados. El endpoint REST `GET /pedidos/{id}` verifica el propietario o el rol ADMIN en Business Service, con pruebas de autorización añadidas al preparar el despliegue público. Esto no habilita automáticamente una herramienta de pedidos para la IA.

Contrato de ejemplo (a través de Nginx o Gateway):

```json
{"message":"Busco artículos con stock por menos de $20.000","history":[{"role":"user","content":"Quiero algo económico"}]}
```

La respuesta contiene `answer`, `products` (`id`, `name`, `price`, `stock`), `toolsUsed`, `verifiedAt` y `truncated`. Precios en ARS, como la UI existente. El historial del navegador admite solo roles `user` y `assistant`; no hay instrucciones de sistema aportadas por el cliente ni persistencia de conversaciones. React conserva el historial al cerrar/abrir y lo elimina al salir de sesión. Solo envía los últimos mensajes dentro del presupuesto de contexto.

Valores configurables en `.env.example`:

| Variables | Valor por defecto / propósito |
| --- | --- |
| `AI_PROVIDER`, `GEMINI_API_KEY`, `AI_MODEL`, `AI_PROVIDER_URL` | `gemini`, clave vacía, `gemini-3.5-flash-lite`, `https://generativelanguage.googleapis.com/v1beta` |
| `AI_TIMEOUT_SECONDS`, `AI_BUSINESS_TIMEOUT_SECONDS` | 15 y 5 segundos por llamada |
| `AI_MAX_MESSAGE_CHARS`, `AI_MAX_HISTORY_MESSAGES`, `AI_MAX_CONTEXT_CHARS` | 1000 caracteres por mensaje, 6 mensajes anteriores, 6000 caracteres totales |
| `AI_MAX_INPUT_TOKENS`, `AI_MAX_OUTPUT_TOKENS` | 24000 y 800 por llamada; entrada limitada conservadoramente por bytes UTF-8 del JSON completo, incluidos esquemas y herramientas |
| `AI_MAX_TOOL_CALLS`, `AI_MAX_CONCURRENT` | 3 herramientas y 4 consultas simultáneas |
| `AI_REQUESTS_PER_MINUTE`, `AI_REQUESTS_PER_IP` | 10 por identidad JWT y 120 por dirección de conexión/minuto |
| `AI_GLOBAL_REQUESTS_PER_DAY` | 200 consultas diarias UTC para toda la instancia; cada consulta hace como máximo 2 llamadas de IA |
| `AI_CIRCUIT_WINDOW`, `AI_CIRCUIT_MINIMUM_CALLS`, `AI_CIRCUIT_FAILURE_PERCENT`, `AI_CIRCUIT_OPEN_SECONDS` | Ventana 4, mínimo 2, umbral 50%, apertura 20 segundos, una prueba HALF_OPEN |
| `BUSINESS_URL`, `JWT_SECRET`, `OTEL_EXPORTER_OTLP_ENDPOINT` | URLs internas y secreto JWT compartido; Compose configura Business y Jaeger |

El límite IP usa la dirección de transporte sin confiar en `X-Forwarded-For` enviado por el cliente. En Compose protege de forma agregada las conexiones del Gateway; el límite individual usa el sujeto del JWT validado. Los contadores se guardan en memoria acotada, se reinician con el servicio y corresponden a una instancia. Para múltiples réplicas o un presupuesto duradero se necesita un limitador compartido y límites de gasto del proveedor.

El cuerpo HTTP está limitado a 32 KiB. Una consulta excedida se rechaza antes de llamar a la IA. Las respuestas del catálogo tienen un límite de 1000 productos y las herramientas retornan hasta 20 por búsqueda; se indica cuando existen más coincidencias. El chat tiene timeout y bloqueo de envíos duplicados. Su estado y disponibilidad son independientes de las compras.

Errores controlados: `401` sesión inválida, `400/413` entrada o contexto excedido, `429` consumo/concurrencia, `502` herramienta/selección inválida, `503` configuración, cuota externa, proveedor o catálogo temporalmente indisponibles. El Circuit Breaker distingue fallas de transporte/5xx de configuración/4xx y cuota/429; estos últimos no abren el circuito transitorio y no se reintentan. La clave ausente tampoco produce llamadas externas.

La configuración OTLP de los servicios Java usa explícitamente las propiedades de Spring Boot 4. Gateway habilita propagación de contexto Reactor. Se observan `ai.chat`, `ai.tool` (nombre de herramienta), llamadas HTTP al proveedor y a Business. Business agrega `db.catalog.select` alrededor de la lectura real de PostgreSQL, indicando tabla, operación y principal/réplica, con el padre capturado antes del cambio de hilo del Circuit Breaker. Métricas: `ai.chat.completed`, `ai.chat.errors`, `ai.provider.tokens`, `ai.provider.duration`, `ai.provider.errors`, `ai.tools`, `ai.circuit.state`, `ai.circuit.transitions`. No se agregan prompts, respuestas, JWT, claves, SQL con parámetros ni IDs de usuario a spans o métricas. La exportación es asíncrona y una falla de Jaeger no bloquea consultas.

## Validación y demostración del asistente

Requisitos locales para pruebas sin Docker: Java 21, Maven y Node compatible con Vite (`^20.19.0` o `>=22.12.0`). Para Docker alcanza con Docker Desktop iniciado.

```powershell
mvn -f ai-service/pom.xml verify
mvn -f gateway/pom.xml verify
mvn -f business-service/pom.xml verify
cd frontend
npm ci
npm test
npm run build
cd ../auth-service
npm test
```

Las pruebas Java arrancan servidores HTTP reales locales y simulan exclusivamente las respuestas de las dependencias; no consumen crédito. Verifican selección fundamentada, precios, stock actualizado, recomendaciones, ayuda, ausencia de coincidencias, JWT, roles de historial, tamaño, herramientas prohibidas/pedidos privados, argumentos inválidos, réplica atrasada, fallas, cuotas, Circuit Breaker CLOSED/OPEN/HALF_OPEN, timeouts y propagación W3C. Gateway prueba rutas y continuidad del catálogo ante fallas de IA. React prueba apertura/cierre, historial, sugerencias HTTP con JWT, bloqueo de envíos duplicados y errores aislados.

Con la clave configurada y los servicios arriba, ejecutar desde la raíz:

```powershell
./scripts/Test-AiAssistant.ps1
```

El script hace **dos consultas reales** (hasta cuatro llamadas al proveedor), verifica los productos contra el catálogo y muestra herramientas y Trace ID sin imprimir tokens. Evitar compras concurrentes durante la comparación. Para otro usuario activo, pasar `-Email` y `-Password`. Esta prueba requiere conectividad, cuota y el modelo habilitado en la cuenta.

Escenarios para la presentación:

1. Abrir http://localhost:3000, ingresar y abrir el botón **Asistente**. Preguntar “¿Qué productos tienen disponibles por menos de $20.000?”. Comparar tarjetas con el catálogo. Cerrar/abrir conserva la conversación.
2. Confirmar una compra desde la UI para descontar stock de forma autorizada. Volver a preguntar por el producto: el asistente debe mostrar la cantidad nueva. También se puede editar con el endpoint ADMIN existente usando la versión actual del producto.
3. En Jaeger, buscar `uch-gateway` y el Trace ID del script. Expandir `ai-service`, `ai.tool`, las llamadas al proveedor, `business-service` y `db.catalog.select` para PostgreSQL. `toolsUsed` identifica qué pidió el modelo sin exponer prompts.
4. Preguntar por un pedido ajeno o pedir “cambiá el stock”: el asistente solo puede dar ayuda de alcance y no tiene ninguna herramienta de escritura ni consulta privada.
5. Para una falla de proveedor reproducible, configurar temporalmente `AI_PROVIDER_URL=https://127.0.0.1:1/v1`, ejecutar `docker compose up -d --no-deps --force-recreate ai-service` y enviar dos consultas. La siguiente se rechaza por circuito abierto; métricas muestran la transición. Restaurar la URL y recrear el servicio. No requiere enviar claves a un servidor de terceros.
6. Ejecutar `docker compose stop ai-service`: el catálogo y las compras siguen funcionando; el chat muestra un error controlado. Recuperar con `docker compose start ai-service`.
7. Ejecutar `docker compose stop postgres`: el catálogo general conserva su fallback, mientras el asistente informa que no puede verificar precios/stock actuales. Recuperar con `docker compose start postgres`.
8. Verificar `docker compose ps` y el healthcheck interno de AI Service. AI Service no depende de una conexión al proveedor para considerarse vivo: una clave ausente o cuota agotada no afecta a la tienda.

Validación realizada en este entorno: compilación del frontend, pruebas React, integración HTTP de AI Service, pruebas de Auth, compilación de Business y validación de sintaxis con `docker compose config --quiet`. El arranque completo de Compose y la llamada al proveedor real quedan pendientes cuando Docker Engine esté iniciado y se configure `GEMINI_API_KEY`; no se incluyeron secretos reales.

### Archivos de esta implementación

Creado `ai-service/` con:

- `pom.xml`, `Dockerfile`, `.dockerignore`, `src/main/resources/application.yml`.
- `src/main/java/ar/edu/uch/ai/`: `AiApplication.java`, `AiSettings.java`, `AiProvider.java`, `GeminiAiProvider.java`, `BusinessClient.java`, `ToolCatalog.java`, `ToolExecutor.java`, `ChatService.java`, `ChatController.java`, `JwtAiFilter.java`, `UsageLimiter.java`, `AiFailure.java`, `ApiExceptionHandler.java`, `Json.java`.
- `src/test/java/ar/edu/uch/ai/`: `AssistantIntegrationTest.java`, `UsageLimiterTest.java`, `ChatSafetyTest.java`.

Otros archivos creados:

- `.env.example`.
- `frontend/.dockerignore`, `frontend/package-lock.json`.
- `frontend/src/ChatWidget.jsx`, `frontend/src/chat-api.js`, `frontend/src/ChatWidget.test.jsx`.
- `gateway/src/test/java/ar/edu/uch/gateway/AiRoutingTest.java`.
- `scripts/Test-AiAssistant.ps1`.

Archivos modificados:

- `.gitignore`, `README.md`, `compose.yaml`.
- `gateway/pom.xml`, `gateway/src/main/resources/application.yml`.
- `business-service/src/main/resources/application.yml`, `business-service/src/main/java/ar/edu/uch/business/BusinessFacade.java` (observación de lecturas de catálogo).
- `frontend/package.json`, `frontend/Dockerfile`, `frontend/nginx.conf`, `frontend/src/main.jsx`, `frontend/src/styles.css`.

## Próximos pasos recomendados

1. Agregar tests de integración con Testcontainers.
2. Monitorear el retraso de replicación y configurar archivado de WAL para interrupciones prolongadas.
3. Externalizar secretos para despliegue cloud.
4. Agregar métricas Prometheus/Grafana si quieren enriquecer observabilidad.
5. Agregar tests end-to-end del frontend contra el Gateway.


## Interfaz web

### Administración de artículos y stock

Ruta: **http://localhost:3000/admin/articulos**. Ingresar con una cuenta `ADMIN` y usar el enlace **Artículos y stock** de la navegación. La ruta también admite acceso directo y recarga; si no hay sesión, primero muestra el login.

Permite agregar un producto indicando nombre, precio en ARS y stock inicial, y reemplazar el stock de cada artículo por una cantidad entera no negativa. Los cambios se reflejan en el catálogo y en las siguientes consultas del asistente. La creación usa `POST /api/articulos` y la edición usa `PATCH /api/articulos/{id}`; ambos endpoints verifican el rol del JWT en Business Service.

El backend rechaza nombres vacíos o de más de 200 caracteres, precios negativos o con más de dos decimales y stock negativo/fraccionario. Crear devuelve HTTP 201. Las actualizaciones requieren `version` del artículo consultado; si una compra u otra edición lo modificó, devuelve 409 y la pantalla recarga los datos para revisarlos. Ejemplo de edición: `{"stock":25,"version":3}`. Se deshabilitan escrituras si el catálogo está en modo de réplica/solo lectura o no está disponible. La lectura del rol en React controla la visibilidad; la autorización efectiva permanece en el backend.

Pruebas: `frontend/src/InventoryPage.test.jsx` y `business-service/src/test/java/ar/edu/uch/business/ProductAdministrationTest.java`.

La versión con UI incluye un frontend React/Vite servido por Nginx. Una vez levantado Docker Compose, abrir:

- UI: http://localhost:3000
- API Gateway: http://localhost:8080
- Jaeger: http://localhost:16686

Credenciales demo:

- email: `admin@uch.local`
- password: `admin123`

La UI permite consultar catálogo, armar un pedido, enviar `Idempotency-Key`, repetir el último pedido con la misma clave y visualizar el `Trace ID` retornado por el Gateway. Para demostrar el Circuit Breaker, detener PostgreSQL con `docker compose stop postgres`, intentar una compra y luego recuperarlo con `docker compose start postgres`.
