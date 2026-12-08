# Manual de Administrador IT — FlowServe SGO

Guía de referencia técnica para el departamento de **IT (`ADMIN_IT`)** encargado de la administración, seguridad y operación 24/7 del sistema.

---

## 1. Gestión de Usuarios y Políticas de Contraseña (`RNF-06`)

Desde el menú **Seguridad y Auditoría** (visible únicamente para el rol `ADMIN_IT`):

1. **Crear Nuevo Usuario:**
   - Captura `usuario` (minúsculas, mínimo 4 caracteres), `Nombre Completo`, `Rol` y `Contraseña Segura`.
   - **Política obligatoria de contraseña:** Mínimo 8 caracteres, al menos 1 letra mayúscula, 1 minúscula, 1 número y 1 carácter especial (`@`, `#`, `$`, `%`, `!`, `*`).
   - Las contraseñas nunca se almacenan en texto plano: se protegen con `PBKDF2WithHmacSHA256` (31,000 iteraciones) y `salt` único de 16 bytes.
2. **Desactivar o Desbloquear Cuentas:**
   - En la tabla **Usuarios Autorizados**, presiona **Desactivar** para revocar acceso inmediato o **Activar/Desbloquear** si un colaborador superó los 5 intentos fallidos de inicio de sesión.

---

## 2. Auditoría de Acceso y Seguridad (`RNF-07`)

En el panel **Auditoría de Accesos e Intentos Fallidos**:
- Filtra por tipo de evento:
  - `LOGIN_EXITOSO`
  - `LOGIN_FALLIDO`
  - `BLOQUEO_CUENTA`
  - `CREACION_USUARIO`
  - `OPERACION_PRIVILEGIADA`
- Cada registro almacena fecha/hora, usuario, rol, resultado (`ÉXITO` / `FALLO`), IP de origen y detalle.
- Haz clic en **Exportar Auditoría (`.csv`)** para generar evidencia auditable.

---

## 3. Gestión de Catálogo y Respaldos

- **Catálogo CRUD:** Solo `ADMIN_IT` y `OPERADOR_ALMACEN` pueden dar de alta, editar o dar de baja lógica materiales desde **Inventario y Búsqueda**.
- **Respaldo de Base de Datos:** Toda la información se almacena de forma atómica en `data/flowserve_db.json` (o en la ruta definida por la variable de entorno `SGO_DATA_DIR`). Programa una copia diaria de este archivo hacia el almacenamiento de respaldo de IT.
- **Disponibilidad 24/7 y Concurrencia (`RNF-05`):** El servidor procesa peticiones concurrentes con Virtual Threads de Java 23 y mantiene sincronización segura mediante `ReentrantReadWriteLock`.
