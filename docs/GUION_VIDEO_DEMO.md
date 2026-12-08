# Guion de Video de Demostración — FlowServe SGO (3–4 minutos)

Usa esta guía paso a paso (por ejemplo con **OBS Studio** o **Xbox Game Bar `Win + G`**) para grabar el video de demostración cubriendo todos los requerimientos evaluados:

1. **[0:00 – 0:25] Presentación y Arranque del Producto:**
   - Muestra el archivo ejecutable `dist/flowserve-sgo-inventario-1.0.0.jar` (o ejecuta `run.bat` / `java -jar dist/flowserve-sgo-inventario-1.0.0.jar`).
   - Muestra la pantalla de inicio de sesión en `http://localhost:8080`.

2. **[0:25 – 0:55] Seguridad y Auditoría (`RNF-06`, `RNF-07`, `RNF-03`):**
   - Intenta iniciar sesión con una contraseña incorrecta para mostrar el mensaje amigable en español con sugerencia correctiva (`RNF-03`).
   - Inicia sesión como **`admin.it`** (`Admin@2026`), entra a **Seguridad y Auditoría** y muestra el registro del intento fallido (`LOGIN_FALLIDO`) y la creación de usuario validando política de contraseña (`RNF-06`).

3. **[0:55 – 1:40] Catálogo CRUD, Búsqueda Rápida y Movimientos en Tiempo Real (`RF-01`, `RF-02`, `RF-03`, `RF-08`):**
   - Entra a **Inventario y Búsqueda**, busca `"Sello"` o `"FS-"` mostrando respuesta instantánea (`< 3s`).
   - Crea o edita un material (`RF-01`).
   - Haz clic en **`+ Entrada`** o **`- Salida`**, registra un movimiento y muestra en la tabla de trazabilidad la fecha, hora e ID de operador automáticos (`RF-03`). Intenta una salida mayor al stock para mostrar la alerta preventiva (`RNF-03`).

4. **[1:40 – 2:25] Descentralización y Solicitudes de Manufactura (`RF-05`, `RF-06`):**
   - Abre una segunda ventana/pestaña de incógnito e inicia sesión como **Manufactura (`mfg.linea1` / `Manuf@2026`)**.
   - Crea una solicitud de material con prioridad `ALTA`.
   - En la ventana de **Almacén/IT**, observa la actualización en tiempo real (`● En vivo`), aprueba y marca como **Entregada**, mostrando cómo se descuenta el stock automáticamente.

5. **[2:25 – 3:00] Reportes y Exportación `.csv` para Finanzas (`RF-07`):**
   - Ve a **Reportes y CSV**, registra un conteo físico en **Discrepancias** y descarga el archivo **Stock Actual (`.csv`)** abriéndolo en Excel.

6. **[3:00 – 3:30] GitHub, Milestones, CI (JUnit 5) y Trello:**
   - Muestra brevemente el repositorio `https://github.com/davidcuss3/flowserve-sgo-inventario` (ramas `master`/`develop`, Milestones `Beta` y `GA`, **GitHub Actions** en verde con JUnit 5) y el tablero de **Trello**.
