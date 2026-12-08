# Arquitectura de la Aplicación — FlowServe SGO

## 1. Visión General

El **Sistema de Gestión Operativo (SGO) de Inventario** de FlowServe implementa una arquitectura cliente-servidor multicapa diseñada para eliminar el cuello de botella del archivo Excel único en las **dos plantas productoras de bombas de la zona norte de la Ciudad de México** y conectar en tiempo real a los cinco departamentos: **Manufactura, Calidad, Finanzas, Ventas e IT**.

```mermaid
flowchart TB
    subgraph Clientes["Capa de Presentación (Navegadores Web - 20+ Usuarios Simultáneos)"]
        OP["Operadores Almacén / Planta"]
        MFG["Equipo de Manufactura"]
        DEP["Finanzas / Calidad / Ventas"]
        IT["Administrador IT"]
    end

    subgraph Servidor["Servidor Web y de Aplicación Java 23 (SgoHttpServer)"]
        WEB["Servidor Web Estático\n(HTML5 / CSS3 / JS / SSE)"]
        API["API REST Concurrente\n(Virtual Threads Java 23)"]
        SEC["Módulo de Seguridad\n(PasswordService PBKDF2 + SessionManager)"]
    end

    subgraph Datos["Capa de Persistencia y Reportes"]
        DB["InventoryDatabase\n(ReentrantReadWriteLock)"]
        JSON["Repositorio Persistente\n(data/flowserve_db.json)"]
        CSV["Generador de Reportes .CSV\n(UTF-8 BOM para Finanzas)"]
    end

    subgraph DevOps["Repositorio de Código e Integración Continua"]
        GIT["Git (master / develop / feature/*)"]
        CI["CI Pipeline\n(GitHub Actions / Travis-CI / Drone + JUnit 5)"]
    end

    OP & MFG & DEP & IT <-->|"HTTP REST + SSE (Tiempo Real)"| WEB
    OP & MFG & DEP & IT <-->|"JSON / Bearer Token"| API
    API --> SEC
    API --> DB
    DB <--> JSON
    DB --> CSV
    GIT -->|"Push / Pull Request"| CI
```

## 2. Componentes de la Arquitectura

| Capa | Componente | Tecnología / Implementación | Responsabilidad |
|---|---|---|---|
| **Cliente / Web** | SPA Operativa | HTML5, CSS3, JavaScript (`resources/web/`) | Interfaz intuitiva (`<2h` capacitación), búsqueda instantánea, alertas en tiempo real vía `EventSource` (SSE). |
| **Servidor Web** | Manejador Estático | `SgoHttpServer.handleStatic` | Entrega la aplicación web y recursos estáticos sin servidor externo (Apache/Nginx opcional como proxy inverso TLS en producción). |
| **Servidor de Aplicación** | Motor REST y SSE | `com.sun.net.httpserver.HttpServer` + `Executors.newVirtualThreadPerTaskExecutor()` | Procesa peticiones concurrentes de `>= 20` usuarios simultáneos con tiempos de respuesta en milisegundos (`< 3s`). |
| **Seguridad** | Control de Acceso | `PasswordService` + `SessionManager` | Hashing `PBKDF2WithHmacSHA256`, validación de complejidad de contraseñas, tokens de sesión y bloqueo tras 5 intentos fallidos. |
| **Datos / Repositorio** | Motor Transaccional | `InventoryDatabase` + `JsonUtil` | Garantiza consistencia ACID en memoria mediante `ReentrantReadWriteLock` y escritura atómica (`ATOMIC_MOVE`) en `data/flowserve_db.json`. |
| **Integración Financiera** | Exportador CSV | `InventoryDatabase.exportarCsv*` | Genera reportes de Stock Actual valuado, Histórico de Consumo, Discrepancias y Auditoría en formato `.csv`. |
| **Control de Versiones y CI** | Git + CI/CD | Git (`master`, `develop`, `feature/*`), `.travis.yml`, `.drone.yml`, `.github/workflows/ci.yml` | Flujo de Pull Requests hacia `develop` y ejecución automática de pruebas `JUnit 5` (`mvn test`) y concurrencia (`SgoSystemTest`). |

## 3. Despliegue Recomendado en Planta FlowServe CDMX

- **Servidor de Aplicación / Web:** Servidor Linux o Windows Server dentro de la intranet de Planta Norte 1 ejecutando Java 23 (`java -cp out com.flowserve.sgo.Main 8080`) como servicio 24/7.
- **Acceso Multi-planta:** Estaciones de trabajo en Planta Norte 1 y Planta Norte 2 conectadas vía red interna (`http://<IP-SERVIDOR>:8080`), opcionalmente detrás de un proxy inverso Nginx con certificado TLS interno.
- **Respaldo de Repositorio de Datos:** Copia programada diaria de `data/flowserve_db.json` hacia almacenamiento de red de IT.
