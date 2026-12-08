# Plan de Proyecto, Milestones y Backlog (GitHub / Gitlo / Zube / Trello)

**Proyecto:** Sistema de Gestión Operativo (SGO) de Inventario — FlowServe (CDMX)  
**Director del Proyecto:** Kevin David Jacobo Oviedo  
**Patrocinador:** FlowServe  

---

## 1. Estrategia de Milestones (Etapas de Madurez)

1. **Milestone 1: `Beta` (Código de Desarrollo — Rama `develop`)**
   - Agrupa el núcleo funcional, base de datos concurrente, autenticación segura, módulo de movimientos/solicitudes, pruebas JUnit y la integración continua.
   - **Objetivo:** Validar los flujos críticos de Almacén y Manufactura, eliminar el cuello de botella del archivo Excel centralizado y verificar concurrencia (`>= 20` usuarios) en entorno de pruebas.
2. **Milestone 2: `General Availability (GA)` (Código Final — Rama `master`)**
   - Agrupa la estabilización, reportes avanzados y exportación `.csv` para Finanzas, auditoría de acceso completa, manejo de errores amigable en español, documentación (`README.md`, Arquitectura) y verificación final de calidad para producción 24/7.
3. **Referencia Futura: `Fuera de Alcance v1.0 (Backlog v2.0)`**
   - Funcionalidades identificadas pero **excluidas explícitamente de la primera versión** para garantizar entrega en tiempo y forma, quedando etiquetadas como `out-of-scope-v1` / `v2.0-backlog`.

---

## 2. Etiquetas (Labels)

| Etiqueta | Uso |
|---|---|
| `prioridad:alta` | Requerimiento crítico para operar en planta |
| `prioridad:media` | Requerimiento importante de gestión y trazabilidad |
| `prioridad:baja` | Mejoras de reportes y usabilidad secundaria |
| `tipo:funcional` | Requerimientos funcionales (`RF-*`) |
| `tipo:no-funcional` | Requerimientos no funcionales (`RNF-*`) |
| `tipo:devops-ci` | Git, ramas, CI/CD, pruebas JUnit y documentación |
| `out-of-scope-v1` | No incluido en v1.0; reservado para v2.0 |
| `depto:manufactura` / `depto:finanzas` / `depto:it` / `depto:almacen` | Departamento beneficiado |

---

## 3. Tareas Detalladas por Milestone (con Tiempo Estimado y Dependencias)

### Milestone: `Beta` (Total estimado: 56 horas)

1. **[RT-01 / DevOps] Configurar repositorio Git, ramas `master`/`develop` y Pipeline CI + JUnit**
   - **Etiquetas:** `tipo:devops-ci`, `prioridad:alta`, `depto:it`
   - **Tiempo estimado:** 4 h
   - **Rama sugerida:** `feature/devops-ci-junit` → PR hacia `develop`
   - **Detalle y justificación:** Inicializar Git, configurar `.gitignore`, proteger flujo `feature/*` → PR → `develop` → `master` y conectar Travis-CI / Drone / GitHub Actions ejecutando `SgoJUnitTest` y `SgoSystemTest`.

2. **[RT-02 / Arquitectura] Implementar Base de Datos Concurrente y Persistencia Atómica**
   - **Etiquetas:** `tipo:no-funcional`, `prioridad:alta`, `depto:it`
   - **Tiempo estimado:** 8 h
   - **Rama sugerida:** `feature/rt02-base-datos-concurrente`
   - **Detalle y justificación:** Reemplazar el archivo Excel único por un repositorio central (`InventoryDatabase` + `ReentrantReadWriteLock` + guardado atómico en JSON) para soportar consulta y escritura simultánea sin corrupción de datos.

3. **[RNF-06] Autenticación Segura con PBKDF2 y Políticas de Complejidad**
   - **Etiquetas:** `tipo:no-funcional`, `prioridad:media`, `depto:it`
   - **Tiempo estimado:** 6 h
   - **Dependencias:** `RT-02`
   - **Rama sugerida:** `feature/rnf06-autenticacion-segura`
   - **Detalle y justificación:** Autenticación con usuario/contraseña únicos por colaborador (Manufactura, Calidad, Finanzas, Ventas, IT, Almacén), exigiendo mínimo 8 caracteres, mayúscula, minúscula, dígito y símbolo (`PasswordService` + `SessionManager`).

4. **[RF-01] Gestión de Registros de Materiales (CRUD)**
   - **Etiquetas:** `tipo:funcional`, `prioridad:media`, `depto:almacen`
   - **Tiempo estimado:** 6 h
   - **Dependencias:** `RT-02`
   - **Rama sugerida:** `feature/rf01-crud-materiales`
   - **Detalle y justificación:** Permitir crear, leer, actualizar y dar de baja lógica refacciones de bombas (SKU, nombre, planta Norte 1/2, pasillo, unidad, stock mínimo, costo unitario y proveedor).

5. **[RF-06] Consulta de Stock Descentralizada en Tiempo Real**
   - **Etiquetas:** `tipo:funcional`, `prioridad:alta`, `depto:manufactura`, `depto:ventas`
   - **Tiempo estimado:** 6 h
   - **Dependencias:** `RT-02`, `RF-01`
   - **Rama sugerida:** `feature/rf06-consulta-descentralizada`
   - **Detalle y justificación:** Eliminar la dependencia del Excel en poder de una sola persona. Todo usuario autorizado visualiza existencias en vivo mediante API REST y actualizaciones automáticas SSE (`/api/events`).

6. **[RF-02 & RF-03] Registro de Movimientos en Tiempo Real y Trazabilidad Completa**
   - **Etiquetas:** `tipo:funcional`, `prioridad:alta`, `depto:almacen`
   - **Tiempo estimado:** 8 h
   - **Dependencias:** `RT-02`, `RNF-01`, `RF-01`, `RNF-06`
   - **Rama sugerida:** `feature/rf02-rf03-movimientos-trazabilidad`
   - **Detalle y justificación:** Registrar entradas y salidas inmediatamente descontando/sumando stock, validando existencias y guardando automáticamente fecha, hora, ID del operador, stock anterior y stock nuevo.

7. **[RF-05] Módulo de Solicitudes Internas de Manufactura**
   - **Etiquetas:** `tipo:funcional`, `prioridad:media`, `depto:manufactura`
   - **Tiempo estimado:** 8 h
   - **Dependencias:** `RF-06`
   - **Rama sugerida:** `feature/rf05-modulo-solicitudes`
   - **Detalle y justificación:** Permitir a Manufactura generar solicitudes con prioridad (`ALTA`, `MEDIA`, `BAJA`) y darles seguimiento (`PENDIENTE` → `APROBADA` → `ENTREGADA` / `RECHAZADA`). Al entregar, el stock se descuenta automáticamente.

8. **[RNF-01 & RF-08] Interfaz Web Intuitiva y Búsqueda Rápida Instantánea**
   - **Etiquetas:** `tipo:funcional`, `tipo:no-funcional`, `prioridad:alta`, `depto:almacen`
   - **Tiempo estimado:** 10 h
   - **Dependencias:** `RT-01`, `RF-06`, `RNF-04`
   - **Rama sugerida:** `feature/rnf01-rf08-ui-busqueda`
   - **Detalle y justificación:** Interfaz limpia en español para que el 95% de operadores use el sistema con < 2 horas de capacitación, incluyendo guía rápida integrada y búsqueda instantánea por código, nombre, planta y estado (`< 3s`).

---

### Milestone: `General Availability (GA)` (Total estimado: 26 horas)

9. **[RF-07] Generación de Reportes Básicos y Exportación `.csv` para Finanzas**
   - **Etiquetas:** `tipo:funcional`, `prioridad:baja`, `depto:finanzas`, `depto:calidad`
   - **Tiempo estimado:** 8 h
   - **Dependencias:** `RF-06`
   - **Rama sugerida:** `feature/rf07-reportes-csv-finanzas`
   - **Detalle y justificación:** Reportes de Stock Actual valuado en MXN, Histórico de Consumo y registro/resolución de Discrepancias físicas, descargables en `.csv` compatible con Excel (UTF-8 con BOM).

10. **[RNF-07] Auditoría de Acceso, Intentos Fallidos y Bloqueo Temporal**
    - **Etiquetas:** `tipo:no-funcional`, `prioridad:media`, `depto:it`
    - **Tiempo estimado:** 5 h
    - **Dependencias:** `RNF-06`
    - **Rama sugerida:** `feature/rnf07-auditoria-accesos`
    - **Detalle y justificación:** Registrar cada inicio de sesión exitoso o fallido con IP y timestamp, bloquear 5 minutos tras 5 fallos consecutivos y auditar operaciones privilegiadas de `ADMIN_IT`.

11. **[RNF-04 & RNF-05] Pruebas de Concurrencia (`>= 20` Usuarios) y Respuesta `< 3s`**
    - **Etiquetas:** `tipo:no-funcional`, `prioridad:media`, `depto:it`
    - **Tiempo estimado:** 5 h
    - **Dependencias:** `RT-02`
    - **Rama sugerida:** `feature/rnf04-rnf05-concurrencia`
    - **Detalle y justificación:** Servidor HTTP con Virtual Threads de Java 23 y prueba automatizada con 25 clientes HTTP concurrentes verificando consistencia exacta del inventario y latencia < 3 segundos.

12. **[RNF-03] Manejo de Errores Amigable en Español con Sugerencias Correctivas**
    - **Etiquetas:** `tipo:no-funcional`, `prioridad:baja`, `depto:almacen`
    - **Tiempo estimado:** 4 h
    - **Dependencias:** `RNF-01`
    - **Rama sugerida:** `feature/rnf03-errores-amigables`
    - **Detalle y justificación:** Estandarizar mensajes de error claros en español + sugerencia accionable tanto en API REST (`FriendlyException`) como en alertas/toasts de la interfaz web.

13. **[GA-Release] Documentación de Arquitectura, `README.md` y Release `v1.0.0` en `master`**
    - **Etiquetas:** `tipo:devops-ci`, `prioridad:alta`, `depto:it`
    - **Tiempo estimado:** 4 h
    - **Rama sugerida:** `release/v1.0.0` → PR hacia `master`
    - **Detalle y justificación:** Consolidar `develop` en `master`, documentar arquitectura de aplicación/web/repositorios y publicar versión GA lista para operación 24/7.

---

## 4. Elementos NO Cubiertos en v1.0 (Categorizados para Referencia Futura — `out-of-scope-v1`)

Para mantener el alcance realista de la Fase 2 y asegurar la entrega oportuna de la primera versión, las siguientes funcionalidades **quedan fuera de v1.0** y documentadas para **v2.0**:

| ID Futuro | Elemento Fuera de Alcance v1.0 | Etiqueta | Justificación / Alternativa en v1.0 | Estimación v2.0 |
|---|---|---|---|---|
| `FUT-01` | Integración bidireccional en vivo con SAP / ERP corporativo | `out-of-scope-v1` | Requiere permisos de red corporativa global; en v1.0 se cubre con exportación `.csv` para Finanzas. | 40 h |
| `FUT-02` | Base de datos relacional distribuida (PostgreSQL / Oracle RAC) | `out-of-scope-v1` | En v1.0 la persistencia atómica JSON con `ReentrantReadWriteLock` cubre las 2 plantas CDMX sin requerir motor externo. | 24 h |
| `FUT-03` | App móvil nativa Android/iOS y lectores RFID / código de barras | `out-of-scope-v1` | En v1.0 la interfaz web responsiva funciona en navegador móvil y escritorio. | 36 h |
| `FUT-04` | Autenticación SSO / Active Directory y alertas por correo SMTP | `out-of-scope-v1` | En v1.0 se usa autenticación local segura PBKDF2 con auditoría interna y alertas visuales en tiempo real. | 16 h |
| `FUT-05` | Pronóstico de demanda y reorden automático con IA | `out-of-scope-v1` | En v1.0 se manejan umbrales de `stockMinimo` configurables por material. | 30 h |
