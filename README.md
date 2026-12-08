# FlowServe SGO — Sistema de Gestión Operativo de Inventario

[![FlowServe SGO CI](https://github.com/davidcuss3/flowserve-sgo-inventario/actions/workflows/ci.yml/badge.svg)](https://github.com/davidcuss3/flowserve-sgo-inventario/actions/workflows/ci.yml)

---

## Tabla de Contenidos

1. [Resumen Ejecutivo](#1-resumen-ejecutivo)
   - [Descripción](#descripción)
   - [Problema Identificado](#problema-identificado)
   - [Solución](#solución)
   - [Arquitectura](#arquitectura)
2. [Requerimientos del Sistema](#2-requerimientos-del-sistema)
3. [Instalación y Despliegue](#3-instalación-y-despliegue)
   - [Ambiente de Desarrollo](#ambiente-de-desarrollo)
   - [Ejecución Manual de Pruebas](#ejecución-manual-de-pruebas)
   - [Producción Local y Nube (Heroku)](#producción-local-y-nube-heroku)
4. [Configuración](#4-configuración)
5. [Uso del Sistema](#5-uso-del-sistema)
   - [Referencia para Usuario Final](#referencia-para-usuario-final)
   - [Referencia para Usuario Administrador](#referencia-para-usuario-administrador)
6. [Contribución](#6-contribución)
7. [Roadmap (Futuras Versiones)](#7-roadmap-futuras-versiones)
8. [Producto, Entregables y Enlaces](#8-producto-entregables-y-enlaces)

> 📚 **Documentación extendida (compatible con GitHub Docs / ReadTheDocs.io):**  
> [Inicio Docs](docs/index.md) · [Arquitectura](docs/ARQUITECTURA.md) · [Manual de Usuario Final](docs/MANUAL_USUARIO.md) · [Manual de Administrador IT](docs/MANUAL_ADMINISTRADOR.md) · [Milestones y Plan](docs/PLAN_PROYECTO_Y_MILESTONES.md) · [Guía de Contribución](CONTRIBUTING.md) · [Guion Video Demo](docs/GUION_VIDEO_DEMO.md)

---

## 1. Resumen Ejecutivo

### Descripción
**FlowServe SGO** es una aplicación web multiusuario en tiempo real desarrollada en **Java 23** para gestionar el inventario de materiales y refacciones industriales de las **dos plantas productoras de bombas de FlowServe en la zona norte de la Ciudad de México**, conectando a los departamentos de **Manufactura, Calidad, Finanzas, Ventas e IT**.

### Problema Identificado
Las plantas presentaban cuellos de botella operativos derivados de dos causas raíz:
- **Centralización limitante:** El inventario se controlaba en un único archivo de Excel que no estaba disponible para el equipo de Manufactura al generar solicitudes de material.
- **Falta de capacitación y visibilidad:** Carencia de herramientas simples y descentralizadas, provocando lentitud en decisiones, errores de stock y retrasos en producción.

### Solución
Se implementó un **Sistema de Gestión Operativo (SGO)** apoyado en:
1. **Descentralización y Acceso en Tiempo Real (`RF-06`, `RNF-05`):** Servidor HTTP concurrente con soporte para 20+ usuarios simultáneos y actualización instantánea vía Server-Sent Events (SSE).
2. **Trazabilidad Completa y Solicitudes (`RF-02`, `RF-03`, `RF-05`):** Registro automático de fecha, hora e ID de operador en cada entrada/salida y flujo interno para Manufactura.
3. **Adopción Rápida (`RNF-01`, `RNF-03`):** Interfaz intuitiva en español (`< 2 h` de capacitación), guía rápida integrada y mensajes de error con sugerencias correctivas.
4. **Reportes y Finanzas (`RF-07`):** Exportación directa a `.csv` (UTF-8 con BOM) de Stock Actual valuado, Histórico de Consumo y Discrepancias.

### Arquitectura

```mermaid
flowchart TB
    subgraph Clientes["Capa Cliente (Planta Norte 1 y 2 CDMX)"]
        C1["Operadores Almacén / Manufactura / Calidad / Finanzas / Ventas / IT"]
    end

    subgraph Backend["Servidor Web y de Aplicación Java 23 (SgoHttpServer)"]
        WEB["Servidor Web Estático\n(HTML5 / CSS3 / JS)"]
        REST["API REST + SSE en Tiempo Real\n(Virtual Threads Java 23)"]
        SEC["Seguridad PBKDF2 + SessionManager\n(Auditoría de Accesos)"]
    end

    subgraph Datos["Capa de Datos y Reportes"]
        DB["InventoryDatabase\n(ReentrantReadWriteLock)"]
        JSON["Persistencia Atómica\n(data/flowserve_db.json)"]
        CSV["Exportador .CSV\n(Finanzas y Auditoría)"]
    end

    C1 <-->|"HTTP REST + EventSource (SSE)"| WEB
    C1 <-->|"JSON + Bearer Token"| REST
    REST --> SEC
    REST --> DB
    DB <--> JSON
    DB --> CSV
```

Consulta el detalle completo de componentes en [docs/ARQUITECTURA.md](docs/ARQUITECTURA.md).

---

## 2. Requerimientos del Sistema

| Componente | Requerimiento / Especificación |
|---|---|
| **Lenguaje / Runtime** | **Java JDK 21 o JDK 23** (compilado y probado con `javac 23` / `java 23`). |
| **Servidor Web y de Aplicación** | Embebido mediante `com.sun.net.httpserver.HttpServer` + Virtual Threads de Java (sin servidor Tomcat/WildFly externo requerido; opcional Nginx como proxy inverso TLS en planta). |
| **Base de Datos / Almacenamiento** | Motor transaccional en memoria sincronizado (`InventoryDatabase` con `ReentrantReadWriteLock`) y persistencia atómica en archivo JSON (`data/flowserve_db.json`). |
| **Paquetes Adicionales** | **Cero dependencias externas en tiempo de ejecución.** Para CI/pruebas automatizadas con Maven: **JUnit 5 (`org.junit.jupiter:junit-jupiter:5.11.0`)** y `maven-surefire-plugin:3.5.0`. |
| **Sistema Operativo** | Windows 10/11/Server, Linux o macOS (y compatible con contenedores/PaaS en la nube). |

---

## 3. Instalación y Despliegue

### Ambiente de Desarrollo
1. Instala **Java JDK 21 o 23** y **Git**. *(Opcional: Apache Maven 3.9+ para ejecutar `mvn test`).*
2. Clona el repositorio en la rama `develop`:
   ```bash
   git clone https://github.com/davidcuss3/flowserve-sgo-inventario.git
   cd flowserve-sgo-inventario
   git checkout develop
   ```
3. Compila el proyecto:
   ```bat
   compile.bat
   ```
   O en Linux/macOS:
   ```bash
   mkdir -p out && javac -encoding UTF-8 -d out $(find src/com -name "*.java") && cp -r resources/web out/
   ```

### Ejecución Manual de Pruebas
- **Opción 1 — Suite completa sin dependencias externas (incluye prueba HTTP concurrente de 25 usuarios):**
  ```bat
  test.bat
  ```
- **Opción 2 — Pruebas unitarias y de integración con JUnit 5 (Maven):**
  ```bash
  mvn test
  ```

### Producción Local y Nube (Heroku)

#### Despliegue Local (24/7 con el archivo JAR)
1. Genera o usa el ejecutable en `dist/flowserve-sgo-inventario-1.0.0.jar` (`build-jar.bat`).
2. Ejecútalo en el servidor de planta (puerto por defecto `8080` o el puerto que indiques):
   ```bash
   java -Dsgo.noBrowser=true -jar dist/flowserve-sgo-inventario-1.0.0.jar 8080
   ```
3. Los usuarios de Planta Norte 1 y Planta Norte 2 acceden desde su navegador a `http://<IP-DEL-SERVIDOR>:8080`.

#### Despliegue en la Nube con Heroku
El repositorio ya incluye [Procfile](Procfile), [system.properties](system.properties) y soporte automático de la variable de entorno `PORT` en `Main.java`:
```bash
heroku login
heroku create flowserve-sgo-inventario
git push heroku master
heroku open
```

---

## 4. Configuración

### Archivos de Configuración del Producto
| Archivo / Variable | Propósito |
|---|---|
| `data/flowserve_db.json` | Base de datos persistente autogenerada al primer arranque (catálogo, usuarios, movimientos, solicitudes, discrepancias y auditoría). |
| Variable `PORT` / `SGO_PORT` | Define el puerto HTTP de escucha (prioridad: argumento CLI → `PORT` → `SGO_PORT` → `8080`). |
| Variable `SGO_DATA_DIR` | Ruta personalizada del directorio donde se guarda `flowserve_db.json`. |
| Propiedad `-Dsgo.noBrowser=true` | Desactiva la apertura automática del navegador en servidores headless/nube. |
| [pom.xml](pom.xml) | Configuración de compilación Java y dependencias **JUnit 5**. |
| [.github/workflows/ci.yml](.github/workflows/ci.yml), [.travis.yml](.travis.yml), [.drone.yml](.drone.yml) | Pipelines de Integración Continua. |
| [mkdocs.yml](mkdocs.yml) y [.readthedocs.yaml](.readthedocs.yaml) | Configuración de documentación para **ReadTheDocs.io**. |

### Configuración de los Requerimientos
- **Seguridad (`RNF-06`, `RNF-07`):** Contraseñas protegidas con `PBKDF2WithHmacSHA256` (31,000 iteraciones), longitud mínima 8 caracteres (mayúscula, minúscula, dígito y símbolo) y bloqueo automático de 5 minutos tras 5 intentos fallidos (`MAX_FAILED_ATTEMPTS = 5`).
- **Roles de Acceso:** `ADMIN_IT`, `OPERADOR_ALMACEN`, `MANUFACTURA`, `FINANZAS`, `CALIDAD` y `VENTAS`.
- **Concurrencia (`RNF-05`):** Executor de Virtual Threads (`Executors.newVirtualThreadPerTaskExecutor()`) y `ReentrantReadWriteLock(true)` en `InventoryDatabase`.

---

## 5. Uso del Sistema

### Referencia para Usuario Final
Consulta la guía paso a paso en **[Manual de Usuario Final (docs/MANUAL_USUARIO.md)](docs/MANUAL_USUARIO.md)**. Resumen operativo:
1. Inicia sesión con tu usuario departamental.
2. En **Inventario y Búsqueda**, busca por SKU, nombre, planta o estado (`< 3s`).
3. Usa **`+ Entrada`** / **`- Salida`** para registrar movimientos con trazabilidad automática.
4. En **Solicitudes Manufactura**, crea o atiende pedidos de material.
5. En **Reportes y CSV**, descarga en 1 clic los archivos `.csv` de Stock Actual, Histórico de Consumo y Discrepancias para Finanzas.

### Referencia para Usuario Administrador
Consulta la guía técnica completa en **[Manual de Administrador IT (docs/MANUAL_ADMINISTRADOR.md)](docs/MANUAL_ADMINISTRADOR.md)**. Resumen:
1. Accede con rol `ADMIN_IT` al panel **Seguridad y Auditoría**.
2. Crea colaboradores aplicando políticas de complejidad, desactiva o desbloquea cuentas.
3. Audita todos los inicios de sesión exitosos, intentos fallidos y operaciones privilegiadas (exportable a `.csv`).

#### Cuentas de Demostración Incluidas
| Departamento | Rol | Usuario | Contraseña |
|---|---|---|---|
| IT (Admin) | `ADMIN_IT` | `admin.it` | `Admin@2026` |
| Almacén | `OPERADOR_ALMACEN` | `almacen.norte` | `Almacen@2026` |
| Manufactura | `MANUFACTURA` | `mfg.linea1` | `Manuf@2026` |
| Finanzas | `FINANZAS` | `finanzas.cdmx` | `Finan@2026` |
| Calidad | `CALIDAD` | `calidad.qa` | `Calid@2026` |
| Ventas | `VENTAS` | `ventas.centro` | `Ventas@2026` |

---

## 6. Contribución

El repositorio utiliza dos ramas principales: **`develop`** (Milestone `Beta`) y **`master`** (Milestone `General Availability (GA)`).  
Revisa todos los pasos detallados en **[CONTRIBUTING.md](CONTRIBUTING.md)**:
1. **Clonar:** `git clone https://github.com/davidcuss3/flowserve-sgo-inventario.git`
2. **Crear branch desde `develop`:** `git checkout -b feature/mi-requerimiento develop`
3. **Probar y hacer commit:** `test.bat` / `mvn test` y `git commit`
4. **Enviar Pull Request:** hacia la rama `develop`
5. **Esperar CI y Merge:** verificar que pasen las pruebas en GitHub Actions / Travis-CI / Drone antes de fusionar.

---

## 7. Roadmap (Futuras Versiones)

Los siguientes requerimientos quedaron explícitamente **fuera de la versión 1.0** (`out-of-scope-v1`) y documentados en Issues `#1`–`#4` y Trello para **v2.0**:
- `[FUT-01]` Integración bidireccional en vivo con **SAP / ERP** corporativo (40 h).
- `[FUT-02]` Migración a clúster distribuido **PostgreSQL / Oracle RAC** (24 h).
- `[FUT-03]` Aplicación móvil nativa Android/iOS y lectores **RFID / código de barras** (36 h).
- `[FUT-04]` Autenticación **SSO / Active Directory**, notificaciones SMTP e IA de reorden automático (16 h).

---

## 8. Producto, Entregables y Enlaces

- **Archivo JAR Ejecutable:** [dist/flowserve-sgo-inventario-1.0.0.jar](dist/flowserve-sgo-inventario-1.0.0.jar) y en [GitHub Releases](https://github.com/davidcuss3/flowserve-sgo-inventario/releases)
- **Guion para Video de Demostración:** [docs/GUION_VIDEO_DEMO.md](docs/GUION_VIDEO_DEMO.md)
- **Repositorio GitHub:** https://github.com/davidcuss3/flowserve-sgo-inventario
- **Milestones GitHub:** [Beta](https://github.com/davidcuss3/flowserve-sgo-inventario/milestone/1) · [General Availability (GA)](https://github.com/davidcuss3/flowserve-sgo-inventario/milestone/2)
- **Tablero Trello:** https://trello.com/b/hpLa0F9E/flowserve-sgo-gesti%C3%B3n-de-inventario-beta-y-ga
