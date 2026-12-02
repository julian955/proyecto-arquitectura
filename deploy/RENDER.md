# UCH-Store: demo gratuita en Render

El archivo `render.yaml` de la raíz prepara cinco servicios web gratuitos y PostgreSQL gratuito. MongoDB se conecta a Atlas. El navegador usa únicamente la URL del frontend; Nginx, Gateway y los servicios se comunican por HTTPS público. No hay servidores de bases de datos dentro de contenedores efímeros.

## 1. Subir el proyecto a GitHub

Subir esta carpeta como raíz del repositorio: `render.yaml`, `frontend/`, `gateway/`, `auth-service/`, `business-service/` y `ai-service/` deben quedar en el mismo nivel. No subir `.env`, `node_modules`, `target`, `dist` ni claves reales. `.gitignore` y los archivos `.dockerignore` ya excluyen estos archivos.

Si el repositorio contiene una carpeta adicional por encima del proyecto, mover el proyecto a su raíz o ajustar las rutas de `dockerfilePath` y `dockerContext` en el Blueprint. Render construye imágenes; no ejecuta `docker compose up`.

## 2. Crear MongoDB Atlas gratuito

Crear un cluster Free/M0 y un usuario de base de datos con acceso de lectura/escritura a `uch_auth`. Copiar la URI de **Connect → Drivers**, completar usuario y contraseña y especificar `/uch_auth` antes del `?`:

```text
mongodb+srv://USUARIO:CLAVE@CLUSTER/uch_auth?retryWrites=true&w=majority
```

Esas credenciales son del usuario de base de datos, no del usuario de la tienda. Escapar los caracteres especiales de la contraseña para una URI. No subirla al repositorio. Ver [conexión de Atlas](https://www.mongodb.com/docs/atlas/connect-to-database-deployment/) y [configuración de acceso](https://www.mongodb.com/docs/atlas/security/quick-start/).

Después de crear el servicio `uch-store-auth` en Render, copiar **Connect → Outbound** y agregar todos sus rangos de salida a **Network Access** de Atlas. Si Auth falla inicialmente por falta de acceso, agregar los rangos y volver a desplegarlo. La IP de tu computadora no representa la de Render. Referencias: [salida de Render](https://render.com/docs/outbound-ip-addresses), [lista de acceso Atlas](https://www.mongodb.com/docs/atlas/security/add-ip-address-to-list/).

## 3. Crear el Blueprint

En Render elegir **New → Blueprint**, conectar el repositorio y seleccionar `render.yaml`. Revisar que todos los planes sean **Free**, sin discos ni servicios privados. El Blueprint usa una sola región, Oregon.

Completar las credenciales solicitadas:

| Servicio | Variable | Valor |
| --- | --- | --- |
| `uch-store-auth` | `MONGODB_URI` | URI de Atlas con base `uch_auth` |
| `uch-store-auth` | `ADMIN_EMAIL` | Email para iniciar sesión como administrador |
| `uch-store-auth` | `ADMIN_PASSWORD` | Contraseña propia de al menos 12 caracteres |
| `uch-store-ai` | `GEMINI_API_KEY` | Clave de Google AI Studio con cuota disponible |

Referencia sin secretos en `deploy/render.env.example`. Render no lee el `.env` de tu computadora. El login público no ofrece ni precompleta `admin123`.

`JWT_SECRET` se genera una vez en Auth y se comparte con los otros servicios. No generar un secreto diferente en cada servicio. Esa referencia es válida porque el secreto se genera directamente; Render no permite referenciar una variable que a su vez sea una referencia a otra variable. Por ese motivo el Blueprint no encadena variables `PUBLIC_HOST`.

También se solicitan cinco valores de conexión, que deben cargarse como **hostnames sin `https://` ni rutas**:

| Servicio donde cargar | Variable | Host público que corresponde |
| --- | --- | --- |
| `uch-store-ai` | `BUSINESS_HOSTPORT` | Host de `uch-store-business` |
| `uch-store-gateway` | `AUTH_HOSTPORT` | Host de `uch-store-auth` |
| `uch-store-gateway` | `BUSINESS_HOSTPORT` | Host de `uch-store-business` |
| `uch-store-gateway` | `AI_HOSTPORT` | Host de `uch-store-ai` |
| `uch-store` | `GATEWAY_UPSTREAM` | Host de `uch-store-gateway` |

Si todavía no existen los servicios y no conocés los dominios definitivos, cargar **`localhost:10000` en esos cinco campos solamente** para permitir la creación inicial. Es un valor temporal: la tienda aún no podrá iniciar sesión ni consultar servicios, pero los health checks pueden arrancar. No usar dominios adivinados que puedan pertenecer a otra aplicación.

Una vez creados los recursos, abrir cada backend en Render y copiar su URL pública real. Quitar `https://` y cualquier `/` final. En **Environment** de los servicios consumidores, reemplazar los cinco valores temporales según la tabla y seleccionar **Save and deploy**. Por ejemplo, una URL `https://uch-store-business-abcd.onrender.com` se carga como `uch-store-business-abcd.onrender.com`. PostgreSQL y Auth deben estar listos antes de probar las conexiones. Referencia del formato: [Blueprints de Render](https://render.com/docs/blueprint-spec).

Si Render sigue mostrando errores de `PUBLIC_HOST`, comprobar que el commit corregido de `render.yaml` se haya subido a la rama conectada. Al modificar un hostname más adelante, actualizar sus consumidores. Los campos `sync: false` se mantienen manualmente; no se recalculan al sincronizar el Blueprint.

La cuenta ADMIN se crea solamente si no existe ese email. Cambiar `ADMIN_PASSWORD` después del primer inicio no reemplaza la contraseña de una cuenta existente. Usar una base nueva para esta demo y guardar las credenciales iniciales.

## 4. Revisar el arranque

| Servicio | Health check | Configuración relevante |
| --- | --- | --- |
| Auth | `/actuator/health` | Atlas, administrador inicial y JWT |
| Business | `/actuator/health` | PostgreSQL de Render por red interna, JDBC con SSL |
| AI | `/actuator/health` | Gemini y URL HTTPS pública de Business |
| Gateway | `/actuator/health` | URLs HTTPS públicas de Auth, Business y AI |
| Frontend | `/healthz` | Proxy HTTPS a Gateway y rutas React |

Todos escuchan en `PORT=10000`. Abrir la URL pública del servicio **uch-store** cuando los cinco estén listos. `/admin/articulos` permite crear productos y editar stock con la cuenta ADMIN configurada. Los datos locales no se migran automáticamente: se cargan los productos iniciales en la base nueva.

La consulta de pedidos de Business verifica propietario o rol ADMIN. El asistente continúa sin herramientas para consultar pedidos ni escribir datos.

## 5. Preparar la presentación

Los servicios gratuitos pueden estar dormidos. Antes de la demo, tomar las cinco URLs reales de Render y ejecutar una sola vez:

```powershell
node scripts/warm-render-demo.mjs --frontend=https://TU-FRONTEND.onrender.com --auth=https://TU-AUTH.onrender.com --business=https://TU-BUSINESS.onrender.com --ai=https://TU-AI.onrender.com --gateway=https://TU-GATEWAY.onrender.com
```

Hace cinco health checks en paralelo, con espera máxima de dos minutos; no consulta Gemini, no crea pedidos y no mantiene los servicios despiertos periódicamente. Si alguno aún no está listo, revisar Render y repetir antes de presentar.

Luego iniciar sesión, revisar productos, abrir **Artículos y stock**, realizar una compra y consultar stock al asistente. Para ejecutar el smoke test existente contra la nube:

```powershell
./scripts/Test-AiAssistant.ps1 -BaseUrl https://TU-FRONTEND.onrender.com -Email TU_ADMIN_EMAIL -Password TU_ADMIN_PASSWORD
```

Ese último script consume dos consultas reales de IA; usar un entorno sin compras concurrentes para comparar stock.

## Límites de esta variante

Render suspende los servicios Free tras 15 minutos sin tráfico, y comparte 750 horas mensuales entre todos los servicios del workspace. Cinco servicios despiertos consumen cinco horas por hora transcurrida. PostgreSQL Free vence a los 30 días. Si ya existe una base gratuita en la cuenta, revisar el límite antes de crear otra. Ver [limitaciones oficiales](https://render.com/docs/free).

El Blueprint no solicita planes pagos ni discos. Revisar el uso de ancho de banda y minutos de compilación en el dashboard y configurar los límites de gasto disponibles; no se promete uso ilimitado gratuito. Gemini y Atlas tienen sus propias cuotas.

Jaeger y la réplica PostgreSQL quedan fuera de Render en esta demo. La exportación OTLP se desactiva; permanecen los Trace IDs y logs de las aplicaciones. Al fallar PostgreSQL, Business responde 503 porque no hay réplica remota. Docker Compose local conserva Jaeger, réplica y puertos originales.

Los servicios backend tienen URL pública porque Free no recibe tráfico por red privada. Conservan JWT y autorización, pero esta variante es para una demostración académica y no equivale a una instalación de producción con red privada, backups y servicios siempre activos. Los límites de memoria JVM se ajustaron para instancias pequeñas; si hay reinicios por falta de memoria, revisar los logs y reducir carga para la demo.

## Problemas frecuentes

- **Login 502/504 al primer intento:** algún servicio está despertando; ejecutar los health checks y reintentar cuando estén listos.
- **Auth no inicia:** revisar URI, contraseña codificada, nombre de base y rangos de salida autorizados en Atlas. En producción también se exigen las credenciales ADMIN y un JWT distinto del secreto local.
- **401 entre servicios:** verificar que todos copien `JWT_SECRET` de Auth. Cerrar sesión y volver a entrar después de cambiarlo.
- **502/503 del catálogo:** comprobar la salud de Business y PostgreSQL; revisar también la fecha de vencimiento de la base gratuita.
- **Asistente sin configuración/cuota:** completar `GEMINI_API_KEY` en AI y desplegar nuevamente. No va en el frontend.
- **Cambios de frontend no aparecen:** reconstruir el servicio; `VITE_DEMO_MODE` se aplica al compilar.
- **404 al recargar `/admin/articulos`:** usar el servicio Docker del frontend definido por el Blueprint, que sirve las rutas React mediante Nginx.
- **Build de AI falla con `unix:///dev/otel-grpc.sock`:** el entorno de compilación está aportando un endpoint OTLP que el exportador Java no admite. `ai-service/pom.xml` aísla las variables de telemetría heredadas en las pruebas Maven. Subir ese archivo y el `render.yaml` actualizado, sincronizar el Blueprint y volver a desplegar AI con el último commit. El grupo `uch-store-java-demo` define `OTEL_TRACES_EXPORTER=none`, `OTEL_METRICS_EXPORTER=none` y `OTEL_LOGS_EXPORTER=none` para el arranque. No cambiar `GEMINI_API_KEY` ni deshabilitar las pruebas para resolver este fallo.

## Validación local

```powershell
mvn -f gateway/pom.xml verify
mvn -f business-service/pom.xml verify
mvn -f ai-service/pom.xml verify
cd auth-service
npm test
cd ../frontend
npm test
```

El Blueprint se verificó contra el esquema JSON oficial de Render. Se probaron las configuraciones de puerto/HTTPS/JDBC y el bootstrap del administrador. El despliegue efectivo en tu cuenta y la conexión a tu Atlas requieren tus valores y siguen siendo pasos a realizar desde Render.

Resultados de esta preparación: **47 pruebas aprobadas** (Gateway 4, Business 8, AI 20, Auth 6 y React 9). El frontend compilado con `VITE_DEMO_MODE=false` no contiene la contraseña demo. Nginx respondió en el puerto 10000, sirvió `/admin/articulos` y conservó el proxy con JWT. Gateway, Business y AI arrancaron con los límites JVM del Blueprint dentro de contenedores de 512 MB; se comprobó salud `UP` y consumos aproximados en reposo de 198, 291 y 193 MiB respectivamente. Esto verifica arranque, no capacidad bajo carga. La prueba de Business utilizó PostgreSQL temporal aislado; no modificó los datos de la tienda local.
