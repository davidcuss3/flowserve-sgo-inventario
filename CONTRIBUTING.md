# Guía de Contribución — FlowServe SGO

¡Gracias por contribuir al **Sistema de Gestión Operativo (SGO) de Inventario de FlowServe**! Este proyecto sigue un flujo **Git Flow** con dos ramas principales (`master` y `develop`).

---

## 1. Clonar el Repositorio

```bash
git clone https://github.com/davidcuss3/flowserve-sgo-inventario.git
cd flowserve-sgo-inventario
```

---

## 2. Sincronizar y Crear un Nuevo Branch

Toda nueva funcionalidad, corrección o documentación parte siempre desde la rama **`develop`** (nunca directamente sobre `master`):

```bash
git checkout develop
git pull origin develop
git checkout -b feature/nombre-corto-del-requerimiento
```

> **Convención de nombres de ramas:**
> - `feature/rfXX-descripcion` para requerimientos funcionales o no funcionales.
> - `fix/descripcion` para correcciones de errores.
> - `docs/descripcion` para cambios de documentación.

---

## 3. Desarrollar y Ejecutar Pruebas Locales

Realiza cambios atómicos y claros, y verifica que todas las pruebas pasen antes de subir tu rama:

```bat
test.bat
```
O con Maven (JUnit 5):
```bash
mvn test
```

Haz commit siguiendo el estándar de mensajes semánticos:

```bash
git add .
git commit -m "feat(modulo): descripcion breve del cambio (RF-XX)"
```

---

## 4. Enviar el Pull Request (PR)

1. Sube tu rama al repositorio remoto:
   ```bash
   git push -u origin feature/nombre-corto-del-requerimiento
   ```
2. Entra a GitHub en `https://github.com/davidcuss3/flowserve-sgo-inventario/pulls` y haz clic en **New pull request**.
3. Selecciona:
   - **base:** `develop`
   - **compare:** `feature/nombre-corto-del-requerimiento`
4. Completa la plantilla de Pull Request enlazando el **Issue** (`Closes #XX`) y el **Milestone** (`Beta` o `General Availability (GA)`).

---

## 5. Esperar Validación de CI y Realizar el Merge

1. Al abrir el PR, el pipeline de Integración Continua (**GitHub Actions / Travis-CI / Drone**) ejecutará automáticamente:
   - `mvn -B test` (pruebas **JUnit 5**)
   - `SgoSystemTest` (pruebas de flujo completo y concurrencia con 25 usuarios)
2. **Espera a que todos los checks aparezcan en verde** y a la aprobación del revisor (Director del Proyecto / IT).
3. Una vez aprobado, realiza **Merge pull request** hacia `develop` y elimina la rama temporal si ya no se requiere.
4. Solo cuando `develop` esté estabilizado y validado para liberación final, se crea un PR desde `develop` hacia `master` (Milestone **GA**).
