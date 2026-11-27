# MiHogar & HogarCoreServer

Ecosistema **Offline-First** para gestión integral del hogar: inventario ubicado en una **maqueta 3D real del departamento**, escaneo de precios y boletas con **CameraX + ML Kit OCR**, importación de **boletas electrónicas en PDF**, control de privacidad multi-usuario (**Precio Aparente**), panel de administración web 3D en vivo y **auto-actualización OTA** de la app Android desde tu propio servidor local.

---

## Características Principales

### 1. App Android (`android-app/`)
- **Gastos y Boletas (Últimas 4 Semanas)**: Historial de compras filtrado automáticamente a las boletas con fecha dentro de las **últimas 4 semanas (28 días)** y totales calculados dinámicamente según la visibilidad de cada ítem (`PUBLIC`, `HIDDEN`, `CAMOUFLAGED` con nombre y precio aparente).
- **Cámara OCR y Boletas PDF**:
  - **Cámara en vivo** (`FixedLiveCameraScanner`) con solicitud de permiso en tiempo de ejecución y modo `COMPATIBLE` para evitar pantalla negra.
  - **Lista de Compras en Vivo y Calculadora (`🛒 Lista`)**: agrega productos manuales o escaneados desde góndola, calcula totales con ofertas condicionales (`X por $Y`, o `$Z` unitario) y guarda cada precio escaneado automáticamente en el historial.
  - **Historial de Precios por Producto con Fechas (`🏷️ Precios`)**: captura minimizable y listado agrupado por nombre de producto con historial cronológico de fechas y tiendas.
  - **Importador de boletas PDF** (`PdfReceiptOcrImporter`) usando `PdfRenderer` en alta resolución, enderezado automático de páginas inclinadas, editor completo (incluido descuento por línea) y **registro automático de precios y ofertas (`RF Lleve N x $`, `RF Precio Antes Ahora`) en el historial de precios** al guardar.
  - Parsers calibrados para flejes de góndola (incluyendo promos `4x$2.390 + P. unitario`) y boletas de Lider Chile (`LiderShelfTagOcrParser`, `LiderReceiptOcrParser`).
- **Hogar 3D y Stock (Creación y Edición In-App)**:
  - Pestaña completamente **desplazable verticalmente** y **minimizable** (`Minimizar 3D` / `Mostrar 3D`) para priorizar la lista de stock visible.
  - Agrega, edita (nombre, habitación/mueble, cantidad, mínimo de alerta, precio de referencia y privacidad `Público`/`Oculto`/`Camuflado`), ajusta rápidamente (`-` / `+`) o elimina objetos de stock directamente desde la app, con filtro de búsqueda y sincronización bidireccional (Room v6 -> `HogarCoreServer`).
  - Visor 3D interactivo (`SafeClickableApartment3DCanvas`): rota con gestos y toca cualquier **cuadro amarillo** (mueble/almacenamiento) para ajustar cantidades (`-1`/`+1`), editar artículos o tocar `+ Agregar Aquí` directo en ese mueble.
  - Seeder idempotente (`MiDepartamento3DSeeder`) con 8 habitaciones/sectores y 29 ubicaciones reales.
- **Calendario, Horarios, Días Libres, Quehaceres y Widget (`Agenda`)**:
  - Vistas **Día**, **Semana**, **Mes**, **Quehaceres** y **Tareas** inspiradas en Business Calendar 2 / Google Calendar, con filtro por persona y privacidad configurable por actividad (`Para todos` / `Solo yo`).
  - Soporta tipos **Evento**, **Clase** y **Trabajo**, bloques semanales con sala/ubicación por bloque (ej. horario universitario) y **horarios de colación/almuerzo diferentes por día**.
  - **Importador de Horarios PDF** (`SchedulePdfOcrImporter` + `UniversitySchedulePdfParser`) calibrado para horarios USACH: extrae asignaturas, horas y la sala específica de cada bloque/día.
  - **Pedir Días Libres / Rangos / Franjas Horarias** (por día completo, rango de fechas o parcial desde cierta hora como `12:00` hasta fin de jornada): cambia el color del día y suspende o recorta automáticamente las actividades afectadas.
  - **Quehaceres del Hogar y Tareas**: quehaceres con o sin hora fija, asignación opcional exclusiva por persona, registro de quién lo completó y a qué hora (o **"Ahora"**), y recalculo dinámico si se realiza antes de tiempo (ej. previsto el martes cada 3 días y hecho el lunes -> próximo el jueves).
  - **Sincronización Google Calendar** bidireccional (`CalendarContract`, reflejando Días Libres) y **Widget de Pantalla de Inicio** (`TodayCalendarWidgetProvider`) con las actividades y quehaceres de hoy.
- **Solicitudes de Compra Multi-Usuario**: solicitudes con **múltiples productos**, editables mientras estén pendientes, alcance simple (`Para todos` o `Solo yo`), botón **`Marcar Comprado`**, caducidad automática a los **7 días** de compradas y **notificaciones tanto a todos los miembros cuando alguien crea/actualiza una solicitud compartida como al solicitante al cumplirse**.
- **Sesión Persistente, Auth Bearer 256-bit, Notificaciones y OTA Horaria**:
  - `AppSessionPrefs` recuerda la URL del servidor, usuario autenticado (`userId`, `apiToken`) y hogar activo al cerrar la app.
  - Autenticación estricta mediante `Authorization: Bearer <tok_256bits>` y hash de PIN **PBKDF2-HMAC-SHA256** (120.000 iteraciones con salt); los tokens heredados/débiles se rotan automáticamente y la app abre el diálogo de login con PIN ante `HTTP 401`.
  - `FullBiDirectionalSyncManager` sincroniza bidireccionalmente sectores 3D, almacenamientos, inventario, precios históricos con fechas, boletas y solicitudes.
  - `HourlyUpdateAndSyncJobService` sincroniza cada **15 minutos** en segundo plano (y cada **30 segundos** mientras la app está abierta) para notificar nuevas solicitudes de compra y compras realizadas, además de revisar cada hora nuevas versiones APK OTA (`SelfHostedApkUpdater` vía `FileProvider`).

### 2. Servidor Independiente y Admin Dashboard (`server-core/`)
- **Backend Kotlin JVM** (`HogarCoreServer.kt`): API REST sin dependencias pesadas usando `com.sun.net.httpserver.HttpServer`, pool de 8 hilos, límite de carga de `5 MB` y persistencia atómica en `server-core/hogar_core_data.json`.
- **Seguridad para Exposición Pública (Cloudflare Tunnel / HTTPS)**:
  - Autenticación estricta solo por Bearer token de 256 bits (`tok_...`) en tiempo constante (sin fallback de cabecera `X-User-Id`).
  - Todas las rutas `/api/v1/admin/*` exigen token de usuario con `isAdmin = true` (`401`/`403`) y redactan `pinHash` y `apiToken` como `[REDACTED]` en las respuestas JSON de `/api/v1/admin/state`.
  - `POST /api/v1/auth/set-pin` bloquea con `403` cualquier intento de sobrescribir un PIN ya activo sin reseteo previo del administrador.
  - Protección anti-fuerza bruta en `/api/v1/auth/login` y `/api/v1/auth/set-pin` usando `CF-Connecting-IP` (cuando entra por proxy local como `cloudflared`): máximo 5 intentos fallidos por usuario o 15 por IP en 15 minutos (`HTTP 429`).
- **Dashboard Web 3D Protegido con Login** (`GET /admin` -> `AdminDashboard.html`):
  - **Compuerta de Login Admin**: requiere iniciar sesión con usuario administrador (`isAdmin = true`) y PIN de 4 dígitos antes de consultar o editar datos del servidor, con soporte multi-sesión y botón `🔒 Cerrar Sesión`.
  - **Vista 3D Three.js interactiva**: haz clic en cualquier habitación o cuadro amarillo para seleccionarlo, arrástralo directamente sobre el piso 3D (`✋ Arrastrar en 3D` o `Shift + Arrastrar`), gira habitaciones completas (`🔄 Girar Habitación en 3D`, `Alt + Arrastrar`, deslizador o botones `±15° / ±90°`) o muévelas con precisión mediante el **pad direccional (`X / Y / Z`)** con paso configurable (`0.05m`, `0.1m`, `0.25m`, `0.5m`).
  - Al mover o girar una habitación/sector, todos sus almacenamientos amarillos se mueven y rotan automáticamente con ella.
  - **Gestión de Stock**: crea, edita (nombre, cantidad, ubicación, visibilidad) o elimina objetos sincronizados al instante.
  - **Boletas Escaneadas y Fechas**: revisa todas las boletas del hogar, identifica boletas sin fecha, agrega o corrige la fecha (`DD/MM/AAAA` o calendario) para incluirlas en el resumen de las últimas 4 semanas y edita cualquier detalle de cabecera o producto (nombre, cantidad, precio, descuento RF, EAN o privacidad).
  - **Usuarios y PIN de 4 Dígitos**: crea usuarios con `mustSetPin = true` para exigirles configurar su PIN en el primer login, resetea PINs y asigna roles por hogar (`OWNER`, `MEMBER`, `READ_ONLY`).
  - **Editor JSON Completo**: inspección y edición directa del estado completo del servidor.

---

## Estructura del Repositorio

```text
MiHogar/
├── android-app/                             # Cliente Android (Kotlin + Jetpack Compose + Room + ML Kit)
│   └── app/
│       ├── build.gradle.kts                 # Dependencias y versión (v4.4.0 / versionCode 15)
│       └── src/main/
│           ├── AndroidManifest.xml          # Permisos CAMERA, INTERNET, REQUEST_INSTALL_PACKAGES + FileProvider
│           ├── res/xml/file_paths.xml       # Rutas FileProvider para instalación OTA
│           └── java/cl/hogar/superapp/
│               ├── MainActivityAndScreens.kt
│               ├── data/local/
│               │   ├── DatabaseEntitiesAndDao.kt
│               │   └── MiDepartamento3DSeeder.kt
│               ├── data/ocr_and_sync/
│               │   ├── LiderOcrAndCameraScanner.kt
│               │   ├── ServerAuthClient.kt
│               │   └── SessionPdfSyncAndOta.kt
│               └── ui/
│                   ├── auth/ServerUserSwitcherDialog.kt
│                   └── components/CameraPdfAnd3DComponents.kt
├── server-core/                             # Servidor JVM independiente + Admin Dashboard
│   ├── build.gradle.kts
│   ├── AdminDashboard.html                  # Panel de administración web 3D v2.0
│   ├── hogar_core_data.json                 # Base de datos JSON persistente
│   ├── apk/
│   │   └── version.json                     # Metadatos OTA (coloca aquí app-debug.apk para OTA)
│   └── src/main/kotlin/cl/hogar/coreserver/
│       ├── HogarCoreServer.kt
│       └── OtaUpdateEndpoints.kt
└── docs/                                    # Documentación y maqueta 3D para GitHub Pages
    ├── index.html
    └── Modelo_3D_Mi_Departamento.html
```

---

## Inicio Rápido

### 1. Levantar el Servidor (`HogarCoreServer`)
Requiere **JDK 21**.

```bash
cd server-core
./gradlew run
```

- Dashboard de Administración: `http://localhost:8080/admin`
- Health check: `http://localhost:8080/api/v1/health`
- Propiedades opcionales de arranque: `-Dhogar.port=8080`, `-Dhogar.db.file=/ruta/a/datos.json` y `-Dhogar.require.ota.auth=true` (opcional para exigir Bearer token también en `/api/v1/app/*`).
- Asegúrate de permitir el puerto TCP `8080` en el firewall local (o exponerlo mediante Cloudflare Tunnel `cloudflared` con HTTPS). Al exponerlo por Cloudflare Tunnel, puedes sumar una política opcional de **Cloudflare Access** sobre `/admin` como capa adicional de seguridad.

### 2. Compilar e Instalar la App Android (`MiHogar`)
Requiere **Android SDK 35** y **JDK 21** (con `android-app/local.properties` apuntando a `sdk.dir`).

```bash
cd android-app

# Generar APK debug en app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleDebug

# O instalar directamente en un celular conectado por USB con Depuración USB activa
./gradlew installDebug
```

### 3. Publicar Actualizaciones OTA para los Teléfonos
1. Incrementa `versionCode` y `versionName` en `android-app/app/build.gradle.kts` y compila `./gradlew assembleDebug`.
2. Copia el APK generado a `server-core/apk/app-debug.apk`.
3. Actualiza `server-core/apk/version.json` con el nuevo `versionCode`, `versionName` y `changelog`.
4. En la app Android, entra a la pestaña **Servidor → Buscar Actualización en Servidor → Descargar e Instalar**.

---

## Resumen de Endpoints API REST

| Método | Ruta | Descripción |
| :--- | :--- | :--- |
| `GET` | `/api/v1/health` | Estado del servicio |
| `GET` | `/admin` | Sirve `AdminDashboard.html` (requiere login admin para API) |
| `GET` | `/api/v1/auth/users` | Lista pública de usuarios (`username`, `displayName`, `mustSetPin`) con rate limit |
| `POST` | `/api/v1/auth/login` | Login con PIN (PBKDF2) o respuesta `MUST_SET_PIN` + bloqueo anti-fuerza bruta (`429`) |
| `POST` | `/api/v1/auth/set-pin` | Configura PIN de 4 dígitos solo si `mustSetPin = true` (`403` si ya existe) |
| `GET` / `POST` | `/api/v1/auth/me` · `/auth/logout` | Verifica sesión actual o revoca el token Bearer activo |
| `GET` / `PUT` | `/api/v1/admin/state` | Lee (con secretos `[REDACTED]`) o actualiza estado (requiere `Bearer` admin) |
| `POST` / `PUT` / `DELETE` | `/api/v1/admin/users` | Administración de usuarios y reseteo de PIN (requiere `Bearer` admin) |
| `GET` | `/api/v1/homes` | Lista los hogares permitidos para el usuario autenticado (`Bearer` obligatorio) |
| `GET` | `/api/v1/homes/{homeId}/model3d` | Modelo 3D e inventario filtrado por privacidad (`Bearer` obligatorio) |
| `POST` | `/api/v1/homes/{homeId}/sync` | Sincronización bidireccional completa del hogar (`Bearer` obligatorio) |
| `GET` | `/api/v1/app/version` | Versión más reciente disponible para OTA |
| `GET` | `/api/v1/app/latest.apk` | Descarga del archivo APK para actualización OTA |

---

## Documentación Detallada

Consulta [docs/index.html](docs/index.html) para la guía técnica interactiva (arquitectura, simulador de privacidad, ejemplos de OCR y referencia de endpoints) y [docs/Modelo_3D_Mi_Departamento.html](docs/Modelo_3D_Mi_Departamento.html) para el visor 3D independiente del departamento.
