# FlowServe SGO — Sistema de Gestión Operativo de Inventario

Sistema de Gestión de Inventario en tiempo real para las **dos plantas productoras de bombas de FlowServe en la zona norte de la Ciudad de México**, conectando de manera descentralizada a los cinco departamentos: **Manufactura, Calidad, Finanzas, Ventas e IT**.

---

## Problemática Resuelta

Anteriormente, el control de inventario dependía de un único archivo de Excel centralizado que no estaba disponible para el equipo de Manufactura, generando cuellos de botella en las solicitudes de material, falta de visibilidad en tiempo real y retrasos en producción.  
**FlowServe SGO** elimina esa centralización mediante una aplicación web concurrente en **Java 23**, con interfaz intuitiva (`< 2 horas` de capacitación), trazabilidad completa de operador y exportación `.csv` para Finanzas.

---

## Arquitectura de la Aplicación

La arquitectura detallada y los diagramas de despliegue se encuentran en [docs/ARQUITECTURA.md](docs/ARQUITECTURA.md).

```mermaid
flowchart LR
    U["Navegadores Planta Norte 1 y 2\n(Manufactura, Almacén, Calidad, Finanzas, Ventas, IT)"]
    -->|"HTTP REST + SSE (Tiempo Real)"| S["Servidor Web y de Aplicación Java 23\n(SgoHttpServer + Virtual Threads)"]
    S --> SEC["Seguridad y Auditoría\n(PBKDF2 + SessionManager)"]
    S --> DB["Repositorio Transaccional\n(InventoryDatabase + ReentrantReadWriteLock)"]
    DB --> JSON["Persistencia Atómica\n(data/flowserve_db.json)"]
    DB --> CSV["Reportes Finanzas\n(Exportación .CSV UTF-8 BOM)"]
```

- **Servidor Web y de Aplicación:** `com.flowserve.sgo.web.SgoHttpServer` (Java 23 Virtual Threads, soporta `>= 20` usuarios simultáneos).
- **Repositorio de Datos:** `com.flowserve.sgo.storage.InventoryDatabase` con bloqueo lector/escritor y persistencia atómica en disco.
- **Repositorio de Código y CI/CD:** Git (`master`, `develop`, `feature/*`) conectado a **GitHub Actions / Travis-CI / Drone** ejecutando pruebas **JUnit 5** y concurrencia.

---

## Estrategia de Ramas (Git Flow)

El repositorio se administra con **dos ramas principales** y ramas únicas por tarea:
- **`master`**: Código final estabilizado correspondiente al milestone **General Availability (GA)**.
- **`develop`**: Código de integración y desarrollo correspondiente al milestone **Beta**.
- **`feature/<tarea>`**: Rama única por requerimiento o tarea; al completarse se integra a `develop` mediante **Pull Request** (revisando que pasen las pruebas en CI).

---

## Milestones, Backlog y Alcance (GitHub / Gitlo / Zube / Trello)

El detalle completo de tareas, etiquetas, tiempos estimados y backlog importable para Trello se encuentra en:
- [docs/PLAN_PROYECTO_Y_MILESTONES.md](docs/PLAN_PROYECTO_Y_MILESTONES.md)
- [docs/trello_backlog.csv](docs/trello_backlog.csv)

### Etapas (Milestones)
1. **`Beta` (56 h estimadas):** Base de datos concurrente (`RT-02`), seguridad PBKDF2 (`RNF-06`), CRUD (`RF-01`), consulta en tiempo real (`RF-06`), movimientos y trazabilidad (`RF-02`, `RF-03`), módulo de solicitudes (`RF-05`), UI intuitiva y búsqueda rápida (`RNF-01`, `RF-08`), CI + JUnit (`RT-01`).
2. **`General Availability (GA)` (26 h estimadas):** Reportes y exportación `.csv` para Finanzas (`RF-07`), auditoría de accesos e intentos fallidos (`RNF-07`), pruebas HTTP con 25 usuarios simultáneos (`RNF-04`, `RNF-05`), errores amigables en español (`RNF-03`) y documentación final.

### Fuera de Alcance en v1.0 (Referencia Futura — `out-of-scope-v1`)
- Integración bidireccional en vivo con SAP/ERP corporativo (cubierto en v1 mediante exportación `.csv`).
- Clúster distribuido PostgreSQL/Oracle RAC o app móvil nativa con RFID/código de barras.
- SSO con Active Directory, alertas SMTP e IA predictiva de reorden.

---

## Integración Continua (CI) y Pruebas JUnit

Se configuraron pipelines listos para **Travis-CI** (`.travis.yml`), **Drone** (`.drone.yml`) y **GitHub Actions** (`.github/workflows/ci.yml`), ejecutando:
1. Pruebas **JUnit 5** (`src/test/java/com/flowserve/sgo/SgoJUnitTest.java`) vía `mvn -B test`.
2. Suite de sistema y concurrencia con **25 usuarios HTTP simultáneos** (`test/com/flowserve/sgo/SgoSystemTest.java`).

---

## Ejecución Local (Windows / JDK 23)

1. **Iniciar el sistema:**
   ```bat
   run.bat
   ```
   Disponible en `http://localhost:8080`.
2. **Ejecutar pruebas locales sin dependencias externas:**
   ```bat
   test.bat
   ```
3. **Ejecutar pruebas JUnit 5 con Maven (opcional / CI):**
   ```bash
   mvn test
   ```

## Cuentas de Demostración
| Departamento | Rol | Usuario | Contraseña |
|---|---|---|---|
| IT (Admin) | `ADMIN_IT` | `admin.it` | `Admin@2026` |
| Almacén | `OPERADOR_ALMACEN` | `almacen.norte` | `Almacen@2026` |
| Manufactura | `MANUFACTURA` | `mfg.linea1` | `Manuf@2026` |
| Finanzas | `FINANZAS` | `finanzas.cdmx` | `Finan@2026` |
| Calidad | `CALIDAD` | `calidad.qa` | `Calid@2026` |
| Ventas | `VENTAS` | `ventas.centro` | `Ventas@2026` |
