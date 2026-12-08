# Manual de Usuario Final — FlowServe SGO

Este manual está diseñado para que cualquier colaborador de **Planta Norte 1**, **Planta Norte 2**, **Manufactura**, **Calidad**, **Finanzas** o **Ventas** opere el sistema con **menos de 2 horas de capacitación (`RNF-01`)**.

---

## 1. Inicio de Sesión (`RNF-06`)

1. Abre tu navegador e ingresa a la URL del sistema (local: `http://localhost:8080`).
2. Captura tu **usuario institucional** y **contraseña** asignados por IT.
   - *Nota de seguridad:* Si ingresas una contraseña incorrecta 5 veces seguidas, tu cuenta se bloqueará automáticamente durante 5 minutos.
3. Una vez dentro, verás en la esquina superior derecha el indicador **`● En vivo`**, que confirma conexión en tiempo real con el servidor.

---

## 2. Resumen en Tiempo Real (`RF-06`)

En la pantalla principal (**Resumen en Tiempo Real**) puedes consultar al instante:
- Total de materiales activos y unidades en almacén.
- **Alertas de Stock Crítico** (materiales con existencias por debajo del mínimo o en cero).
- **Últimos Movimientos** realizados por cualquier operador de planta.

---

## 3. Consulta y Búsqueda Rápida de Material (`RF-08`)

1. En el menú izquierdo selecciona **Inventario y Búsqueda**.
2. Escribe en la barra superior cualquier parte del **código SKU** (ej. `FS-SM`), **nombre**, **pasillo** o **proveedor**.
3. Usa los filtros de **Planta** (`Planta Norte 1`, `Planta Norte 2`) y **Estado** (`NORMAL`, `BAJO`, `AGOTADO`). Los resultados se muestran de forma instantánea (`< 3s`).

---

## 4. Entradas y Salidas de Almacén (`RF-02`, `RF-03`) *(Operadores de Almacén / IT)*

1. Desde **Inventario y Búsqueda**, haz clic en **`+ Entrada`** o **`- Salida`** en la fila del material, o ve directamente a **Entradas y Salidas**.
2. Selecciona el **Material**, el **Tipo** (`ENTRADA` o `SALIDA`), la **Cantidad**, **Referencia** (`OC` u `OT`) y el **Motivo**.
3. Haz clic en **Registrar Movimiento**.
   - El sistema valida que no retires más unidades de las existentes (si falta stock, te mostrará un mensaje claro con una sugerencia correctiva).
   - Se guarda automáticamente la **fecha, hora, tu ID de operador y el stock anterior/nuevo**.

---

## 5. Solicitudes Internas de Manufactura (`RF-05`)

- **Para Manufactura / Calidad:**
  1. Ve a **Solicitudes Manufactura**.
  2. Elige el material, cantidad, prioridad (`ALTA`, `MEDIA`, `BAJA`) y notas de orden de producción.
  3. Haz clic en **Enviar Solicitud**. Podrás ver en vivo cuando pase a `APROBADA` o `ENTREGADA`.
- **Para Almacén:**
  1. En la tabla de seguimiento, usa los botones **Aprobar**, **Entregar** o **Rechazar**.
  2. Al presionar **Entregar**, el stock se descuenta automáticamente del inventario y se genera el registro de trazabilidad.

---

## 6. Reportes y Exportación `.csv` para Finanzas (`RF-07`)

1. Ve a **Reportes y CSV**.
2. Descarga con un clic cualquiera de los archivos listos para abrir en Microsoft Excel:
   - **Stock Actual (`.csv`)**: Incluye costo unitario y valor total en MXN para Finanzas.
   - **Histórico de Consumo (`.csv`)**: Todas las entradas, salidas y ajustes con operador responsable.
   - **Discrepancias (`.csv`)**: Diferencias entre conteo físico y sistema.
3. Si realizas un conteo físico en anaquel, regístralo en **Registrar Conteo Físico / Discrepancia** (puedes marcar la casilla para ajustar el stock automáticamente).
