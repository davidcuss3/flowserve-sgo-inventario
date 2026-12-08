let authToken = localStorage.getItem("sgo_token") || "";
let currentUser = null;
let allMateriales = [];
let eventSource = null;
let toastTimer = null;

const VIEW_TITLES = {
    dashboard: ["Resumen en Tiempo Real", "Visibilidad descentralizada para Planta Norte 1 y Planta Norte 2"],
    inventario: ["Inventario y Búsqueda Rápida", "Consulta instantánea y gestión de catálogo de materiales"],
    movimientos: ["Entradas y Salidas en Tiempo Real", "Registro inmediato con trazabilidad automática de operador"],
    solicitudes: ["Módulo de Solicitudes Internas", "Gestión de requerimientos del área de Manufactura"],
    reportes: ["Reportes y Exportación .CSV", "Informes de Stock Actual, Consumo y Discrepancias para Finanzas"],
    seguridad: ["Seguridad, Usuarios y Auditoría", "Control de accesos, políticas de contraseña e intentos fallidos"]
};

function esc(str) {
    if (str === null || str === undefined) return "";
    return String(str)
        .replace(/&/g, "&amp;")
        .replace(/</g, "&lt;")
        .replace(/>/g, "&gt;")
        .replace(/"/g, "&quot;")
        .replace(/'/g, "&#39;");
}

function money(val) {
    return "$" + Number(val || 0).toLocaleString("es-MX", { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

function numFmt(val) {
    const n = Number(val || 0);
    return Number.isInteger(n) ? String(n) : n.toFixed(2);
}

function showToast(msg, sugerencia = "", isError = false) {
    const el = document.getElementById("global-toast");
    el.className = "toast " + (isError ? "toast-error" : "toast-ok");
    el.innerHTML = `<strong>${esc(msg)}</strong>` + (sugerencia ? `<small>${esc(sugerencia)}</small>` : "");
    el.classList.remove("hidden");
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => el.classList.add("hidden"), isError ? 6500 : 3500);
}

async function api(path, options = {}) {
    const headers = options.headers || {};
    if (authToken) {
        headers["Authorization"] = "Bearer " + authToken;
    }
    if (options.body && typeof options.body === "object") {
        headers["Content-Type"] = "application/json";
        options.body = JSON.stringify(options.body);
    }
    const res = await fetch(path, { ...options, headers });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) {
        const err = new Error(data.error || "Error al comunicarse con el servidor");
        err.sugerencia = data.sugerencia || "";
        err.status = res.status;
        if (res.status === 401 && path !== "/api/auth/login") {
            cerrarSesionLocal();
        }
        throw err;
    }
    return data;
}

// LOGIN & SESIÓN
document.querySelectorAll(".demo-btn").forEach(btn => {
    btn.addEventListener("click", () => {
        document.getElementById("login-username").value = btn.dataset.user;
        document.getElementById("login-password").value = btn.dataset.pass;
        document.getElementById("login-form").dispatchEvent(new Event("submit"));
    });
});

document.getElementById("login-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    const alertBox = document.getElementById("login-alert");
    alertBox.classList.add("hidden");
    const username = document.getElementById("login-username").value.trim();
    const password = document.getElementById("login-password").value;

    try {
        const data = await api("/api/auth/login", {
            method: "POST",
            body: { username, password }
        });
        authToken = data.token;
        localStorage.setItem("sgo_token", authToken);
        currentUser = data.usuario;
        entrarAlSistema();
    } catch (err) {
        alertBox.innerHTML = `<strong>${esc(err.message)}</strong><span>${esc(err.sugerencia)}</span>`;
        alertBox.classList.remove("hidden");
    }
});

document.getElementById("btn-logout").addEventListener("click", async () => {
    try {
        await api("/api/auth/logout", { method: "POST" });
    } catch (_) {}
    cerrarSesionLocal();
});

function cerrarSesionLocal() {
    authToken = "";
    currentUser = null;
    localStorage.removeItem("sgo_token");
    if (eventSource) {
        eventSource.close();
        eventSource = null;
    }
    document.getElementById("app-shell").classList.add("hidden");
    document.getElementById("login-screen").classList.remove("hidden");
}

async function initSession() {
    if (!authToken) return;
    try {
        const data = await api("/api/auth/me");
        currentUser = data.usuario;
        entrarAlSistema();
    } catch (_) {
        cerrarSesionLocal();
    }
}

function entrarAlSistema() {
    document.getElementById("login-screen").classList.add("hidden");
    document.getElementById("app-shell").classList.remove("hidden");

    document.getElementById("user-name").textContent = currentUser.nombreCompleto;
    document.getElementById("user-role").textContent = `${currentUser.departamento} • ${currentUser.rol}`;

    // Permisos de interfaz según rol
    document.getElementById("nav-seguridad").classList.toggle("hidden", !currentUser.esPrivilegiado);
    document.getElementById("btn-nuevo-material").classList.toggle("hidden", !currentUser.puedeModificarCatalogo);
    document.getElementById("mov-form-panel").classList.toggle("hidden", !currentUser.puedeRegistrarMovimientos);
    document.getElementById("sol-form-panel").classList.toggle("hidden", !currentUser.puedeCrearSolicitudes);
    document.getElementById("disc-form-panel").classList.toggle("hidden",
        !(currentUser.puedeRegistrarMovimientos || currentUser.rol === "CALIDAD"));

    conectarSse();
    switchView("dashboard");
    cargarTodo();
}

function conectarSse() {
    if (eventSource) eventSource.close();
    const pill = document.getElementById("live-pill");
    eventSource = new EventSource(`/api/events?token=${encodeURIComponent(authToken)}`);
    eventSource.addEventListener("connected", () => {
        pill.className = "pill pill-live";
        pill.textContent = "● En vivo";
    });
    eventSource.addEventListener("update", () => {
        cargarTodo();
    });
    eventSource.onerror = () => {
        pill.className = "pill pill-offline";
        pill.textContent = "○ Reconectando...";
    };
}

// NAVEGACIÓN
document.querySelectorAll(".nav-item").forEach(btn => {
    btn.addEventListener("click", () => switchView(btn.dataset.view));
});

function switchView(viewName) {
    document.querySelectorAll(".nav-item").forEach(b => b.classList.toggle("active", b.dataset.view === viewName));
    document.querySelectorAll(".view").forEach(v => v.classList.add("hidden"));
    document.getElementById("view-" + viewName).classList.remove("hidden");

    const [title, sub] = VIEW_TITLES[viewName] || ["FlowServe SGO", ""];
    document.getElementById("page-title").textContent = title;
    document.getElementById("page-subtitle").textContent = sub;

    if (viewName === "seguridad" && currentUser?.esPrivilegiado) {
        cargarSeguridad();
    }
}

document.getElementById("btn-guia").addEventListener("click", () => {
    document.getElementById("guia-modal").classList.remove("hidden");
});

async function cargarTodo() {
    await Promise.all([
        cargarDashboard(),
        cargarMateriales(),
        cargarMovimientos(),
        cargarSolicitudes(),
        cargarDiscrepancias(),
        currentUser?.esPrivilegiado ? cargarSeguridad() : Promise.resolve()
    ]);
}

// DASHBOARD
async function cargarDashboard() {
    try {
        const d = await api("/api/dashboard");
        document.getElementById("kpi-materiales").textContent = d.totalMateriales;
        document.getElementById("kpi-unidades").textContent = numFmt(d.totalUnidades);
        document.getElementById("kpi-valor").textContent = money(d.valorInventario);
        document.getElementById("kpi-alertas").textContent = (d.stockBajo || 0) + (d.agotados || 0);
        document.getElementById("kpi-solicitudes").textContent = d.solicitudesPendientes;
        document.getElementById("kpi-discrepancias").textContent = d.discrepanciasAbiertas;
        document.getElementById("concurrent-pill").textContent =
            d.usuariosConectados === 1 ? "1 usuario activo" : `${d.usuariosConectados} usuarios activos`;

        const alertasBody = document.getElementById("dash-alertas-body");
        if (!d.alertasStock.length) {
            alertasBody.innerHTML = `<tr><td colspan="5" class="muted">Sin alertas críticas de stock en este momento.</td></tr>`;
        } else {
            alertasBody.innerHTML = d.alertasStock.map(m => `
                <tr>
                    <td><strong>${esc(m.codigo)}</strong></td>
                    <td>${esc(m.nombre)}</td>
                    <td>${esc(m.planta)}</td>
                    <td>${numFmt(m.stockActual)} / ${numFmt(m.stockMinimo)} ${esc(m.unidad)}</td>
                    <td>${renderEstadoBadge(m.estadoStock)}</td>
                </tr>
            `).join("");
        }

        const movsBody = document.getElementById("dash-movimientos-body");
        if (!d.ultimosMovimientos.length) {
            movsBody.innerHTML = `<tr><td colspan="5" class="muted">Aún no hay movimientos registrados.</td></tr>`;
        } else {
            movsBody.innerHTML = d.ultimosMovimientos.map(mv => `
                <tr>
                    <td>${esc(mv.fechaHora)}</td>
                    <td>${renderTipoMovBadge(mv.tipo)}</td>
                    <td><strong>${esc(mv.materialCodigo)}</strong> ${esc(mv.materialNombre)}</td>
                    <td>${numFmt(mv.cantidad)}</td>
                    <td>${esc(mv.operadorNombre)}</td>
                </tr>
            `).join("");
        }
    } catch (err) {
        showToast(err.message, err.sugerencia, true);
    }
}

function renderEstadoBadge(estado) {
    if (estado === "AGOTADO") return `<span class="badge b-danger">AGOTADO</span>`;
    if (estado === "BAJO") return `<span class="badge b-warn">STOCK BAJO</span>`;
    return `<span class="badge b-ok">NORMAL</span>`;
}

function renderTipoMovBadge(tipo) {
    if (tipo === "ENTRADA") return `<span class="badge b-ok">ENTRADA</span>`;
    if (tipo === "SALIDA") return `<span class="badge b-warn">SALIDA</span>`;
    return `<span class="badge b-info">AJUSTE</span>`;
}

// INVENTARIO Y BÚSQUEDA RÁPIDA (RF-01, RF-06, RF-08)
document.getElementById("inv-search").addEventListener("input", cargarMateriales);
document.getElementById("inv-filter-planta").addEventListener("change", cargarMateriales);
document.getElementById("inv-filter-estado").addEventListener("change", cargarMateriales);

async function cargarMateriales() {
    try {
        const q = encodeURIComponent(document.getElementById("inv-search").value.trim());
        const planta = encodeURIComponent(document.getElementById("inv-filter-planta").value);
        const estado = encodeURIComponent(document.getElementById("inv-filter-estado").value);
        const data = await api(`/api/materiales?q=${q}&planta=${planta}&estado=${estado}`);
        const items = data.items || [];

        if (!q && planta === "TODAS" && estado === "TODOS") {
            allMateriales = items;
            poblarSelectoresMaterial(items);
        } else if (!allMateriales.length) {
            const all = await api("/api/materiales");
            allMateriales = all.items || [];
            poblarSelectoresMaterial(allMateriales);
        }

        const tbody = document.getElementById("inv-table-body");
        if (!items.length) {
            tbody.innerHTML = `<tr><td colspan="9" class="muted">No se encontraron materiales con esos criterios de búsqueda.</td></tr>`;
            return;
        }

        tbody.innerHTML = items.map(m => `
            <tr>
                <td><strong>${esc(m.codigo)}</strong></td>
                <td>
                    <strong>${esc(m.nombre)}</strong>
                    <div class="muted">${esc(m.descripcion)}</div>
                </td>
                <td>${esc(m.categoria)}</td>
                <td>${esc(m.planta)}<div class="muted">${esc(m.ubicacion)}</div></td>
                <td><strong>${numFmt(m.stockActual)}</strong> ${esc(m.unidad)}</td>
                <td>${numFmt(m.stockMinimo)} ${esc(m.unidad)}</td>
                <td>${renderEstadoBadge(m.estadoStock)}</td>
                <td>${money(m.costoUnitario)}</td>
                <td>
                    <div class="action-group">
                        ${currentUser.puedeRegistrarMovimientos ? `
                            <button class="btn btn-sm btn-success" onclick="accesoRapidoMovimiento('${esc(m.id)}','ENTRADA')">+ Entrada</button>
                            <button class="btn btn-sm btn-warn" onclick="accesoRapidoMovimiento('${esc(m.id)}','SALIDA')">- Salida</button>
                        ` : ""}
                        ${currentUser.puedeModificarCatalogo ? `
                            <button class="btn btn-sm btn-outline" onclick="editarMaterial('${esc(m.id)}')">Editar</button>
                            <button class="btn btn-sm btn-danger" onclick="eliminarMaterial('${esc(m.id)}','${esc(m.codigo)}')">Baja</button>
                        ` : ""}
                        ${!currentUser.puedeRegistrarMovimientos && !currentUser.puedeModificarCatalogo ? `<span class="muted">Solo lectura</span>` : ""}
                    </div>
                </td>
            </tr>
        `).join("");
    } catch (err) {
        showToast(err.message, err.sugerencia, true);
    }
}

function poblarSelectoresMaterial(items) {
    const opts = items.map(m =>
        `<option value="${esc(m.id)}">${esc(m.codigo)} — ${esc(m.nombre)} (Stock: ${numFmt(m.stockActual)} ${esc(m.unidad)})</option>`
    ).join("");
    ["mov-material", "sol-material", "disc-material"].forEach(id => {
        const el = document.getElementById(id);
        if (el) {
            const prev = el.value;
            el.innerHTML = opts || `<option value="">Sin materiales</option>`;
            if (prev) el.value = prev;
        }
    });
    actualizarPreviewMovimiento();
}

function accesoRapidoMovimiento(materialId, tipo) {
    switchView("movimientos");
    document.getElementById("mov-material").value = materialId;
    document.getElementById("mov-tipo").value = tipo;
    actualizarPreviewMovimiento();
    document.getElementById("mov-cantidad").focus();
}

// CRUD MODAL MATERIAL
document.getElementById("btn-nuevo-material").addEventListener("click", () => {
    document.getElementById("mat-modal-title").textContent = "Nuevo Material en Catálogo";
    document.getElementById("mat-id").value = "";
    document.getElementById("material-form").reset();
    document.getElementById("mat-stock-group").classList.remove("hidden");
    document.getElementById("material-modal").classList.remove("hidden");
});

function editarMaterial(id) {
    const m = allMateriales.find(x => x.id === id);
    if (!m) return;
    document.getElementById("mat-modal-title").textContent = "Editar Material " + m.codigo;
    document.getElementById("mat-id").value = m.id;
    document.getElementById("mat-codigo").value = m.codigo;
    document.getElementById("mat-nombre").value = m.nombre;
    document.getElementById("mat-desc").value = m.descripcion;
    document.getElementById("mat-categoria").value = m.categoria;
    document.getElementById("mat-planta").value = m.planta;
    document.getElementById("mat-ubicacion").value = m.ubicacion;
    document.getElementById("mat-unidad").value = m.unidad;
    document.getElementById("mat-minimo").value = m.stockMinimo;
    document.getElementById("mat-costo").value = m.costoUnitario;
    document.getElementById("mat-proveedor").value = m.proveedor;
    document.getElementById("mat-stock-group").classList.add("hidden");
    document.getElementById("material-modal").classList.remove("hidden");
}

function cerrarModalMaterial() {
    document.getElementById("material-modal").classList.add("hidden");
}

document.getElementById("material-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    const id = document.getElementById("mat-id").value;
    const payload = {
        codigo: document.getElementById("mat-codigo").value.trim(),
        nombre: document.getElementById("mat-nombre").value.trim(),
        descripcion: document.getElementById("mat-desc").value.trim(),
        categoria: document.getElementById("mat-categoria").value.trim(),
        planta: document.getElementById("mat-planta").value,
        ubicacion: document.getElementById("mat-ubicacion").value.trim(),
        unidad: document.getElementById("mat-unidad").value,
        stockActual: Number(document.getElementById("mat-stock").value || 0),
        stockMinimo: Number(document.getElementById("mat-minimo").value || 0),
        costoUnitario: Number(document.getElementById("mat-costo").value || 0),
        proveedor: document.getElementById("mat-proveedor").value.trim()
    };
    try {
        if (id) {
            await api(`/api/materiales/${id}`, { method: "PUT", body: payload });
            showToast("Material actualizado correctamente.");
        } else {
            await api("/api/materiales", { method: "POST", body: payload });
            showToast("Material creado y disponible en tiempo real para todas las áreas.");
        }
        cerrarModalMaterial();
        await cargarTodo();
    } catch (err) {
        showToast(err.message, err.sugerencia, true);
    }
});

async function eliminarMaterial(id, codigo) {
    if (!confirm(`¿Seguro que desea dar de baja el material ${codigo}?`)) return;
    try {
        await api(`/api/materiales/${id}`, { method: "DELETE" });
        showToast(`Material ${codigo} dado de baja.`);
        await cargarTodo();
    } catch (err) {
        showToast(err.message, err.sugerencia, true);
    }
}

// MOVIMIENTOS (RF-02, RF-03)
["mov-material", "mov-tipo", "mov-cantidad"].forEach(id => {
    document.getElementById(id).addEventListener("input", actualizarPreviewMovimiento);
    document.getElementById(id).addEventListener("change", actualizarPreviewMovimiento);
});

function actualizarPreviewMovimiento() {
    const id = document.getElementById("mov-material").value;
    const tipo = document.getElementById("mov-tipo").value;
    const cant = Number(document.getElementById("mov-cantidad").value || 0);
    const m = allMateriales.find(x => x.id === id);
    const prevEl = document.getElementById("mov-stock-preview");
    if (!m) {
        prevEl.textContent = "";
        return;
    }
    const nuevo = tipo === "ENTRADA" ? m.stockActual + cant : m.stockActual - cant;
    prevEl.textContent = `Stock actual: ${numFmt(m.stockActual)} ${m.unidad} → Nuevo estimado: ${numFmt(nuevo)} ${m.unidad}`;
}

document.getElementById("movimiento-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    try {
        const payload = {
            materialId: document.getElementById("mov-material").value,
            tipo: document.getElementById("mov-tipo").value,
            cantidad: Number(document.getElementById("mov-cantidad").value),
            referencia: document.getElementById("mov-referencia").value.trim(),
            motivo: document.getElementById("mov-motivo").value.trim()
        };
        const res = await api("/api/movimientos", { method: "POST", body: payload });
        showToast(`Movimiento ${res.id} registrado. Nuevo stock: ${numFmt(res.stockNuevo)}.`);
        document.getElementById("mov-cantidad").value = "";
        document.getElementById("mov-motivo").value = "";
        document.getElementById("mov-referencia").value = "";
        await cargarTodo();
    } catch (err) {
        showToast(err.message, err.sugerencia, true);
    }
});

document.getElementById("mov-search").addEventListener("input", cargarMovimientos);
document.getElementById("mov-filter-tipo").addEventListener("change", cargarMovimientos);

async function cargarMovimientos() {
    try {
        const q = encodeURIComponent(document.getElementById("mov-search").value.trim());
        const tipo = encodeURIComponent(document.getElementById("mov-filter-tipo").value);
        const data = await api(`/api/movimientos?q=${q}&tipo=${tipo}`);
        const items = data.items || [];
        const tbody = document.getElementById("mov-table-body");
        if (!items.length) {
            tbody.innerHTML = `<tr><td colspan="8" class="muted">Sin movimientos que coincidan con el filtro.</td></tr>`;
            return;
        }
        tbody.innerHTML = items.map(mv => `
            <tr>
                <td><strong>${esc(mv.id)}</strong></td>
                <td>${esc(mv.fechaHora)}</td>
                <td>${renderTipoMovBadge(mv.tipo)}</td>
                <td><strong>${esc(mv.materialCodigo)}</strong><div class="muted">${esc(mv.materialNombre)}</div></td>
                <td><strong>${numFmt(mv.cantidad)}</strong></td>
                <td>${numFmt(mv.stockAnterior)} → <strong>${numFmt(mv.stockNuevo)}</strong></td>
                <td>${esc(mv.operadorNombre)}<div class="muted">${esc(mv.operadorId)} • ${esc(mv.departamento)}</div></td>
                <td>${esc(mv.motivo)}<div class="muted">${esc(mv.referencia)}</div></td>
            </tr>
        `).join("");
    } catch (err) {
        showToast(err.message, err.sugerencia, true);
    }
}

// SOLICITUDES MANUFACTURA (RF-05)
document.getElementById("solicitud-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    try {
        const payload = {
            materialId: document.getElementById("sol-material").value,
            cantidadSolicitada: Number(document.getElementById("sol-cantidad").value),
            prioridad: document.getElementById("sol-prioridad").value,
            notas: document.getElementById("sol-notas").value.trim()
        };
        const res = await api("/api/solicitudes", { method: "POST", body: payload });
        showToast(`Solicitud ${res.folio} enviada a Almacén.`);
        document.getElementById("sol-cantidad").value = "";
        document.getElementById("sol-notas").value = "";
        await cargarTodo();
    } catch (err) {
        showToast(err.message, err.sugerencia, true);
    }
});

document.getElementById("sol-filter-estado").addEventListener("change", cargarSolicitudes);

async function cargarSolicitudes() {
    try {
        const estado = encodeURIComponent(document.getElementById("sol-filter-estado").value);
        const data = await api(`/api/solicitudes?estado=${estado}`);
        const items = data.items || [];
        const tbody = document.getElementById("sol-table-body");
        if (!items.length) {
            tbody.innerHTML = `<tr><td colspan="9" class="muted">No hay solicitudes en este estado.</td></tr>`;
            return;
        }
        tbody.innerHTML = items.map(s => `
            <tr>
                <td><strong>${esc(s.folio)}</strong></td>
                <td>${esc(s.fechaCreacion)}</td>
                <td><strong>${esc(s.materialCodigo)}</strong><div class="muted">${esc(s.materialNombre)}</div></td>
                <td><strong>${numFmt(s.cantidadSolicitada)}</strong> ${esc(s.unidad)}</td>
                <td>${esc(s.solicitanteNombre)}<div class="muted">${esc(s.departamento)}</div></td>
                <td><span class="badge ${s.prioridad === 'ALTA' ? 'b-danger' : 'b-info'}">${esc(s.prioridad)}</span></td>
                <td>${renderEstadoSolBadge(s.estado)}</td>
                <td>${esc(s.notas)}<div class="muted">${s.atendidoPor ? 'Atendió: ' + esc(s.atendidoPor) : ''}</div></td>
                <td>
                    ${currentUser.puedeAtenderSolicitudes && (s.estado === 'PENDIENTE' || s.estado === 'APROBADA') ? `
                        <div class="action-group">
                            ${s.estado === 'PENDIENTE' ? `<button class="btn btn-sm btn-outline" onclick="cambiarEstadoSol('${esc(s.id)}','APROBADA')">Aprobar</button>` : ""}
                            <button class="btn btn-sm btn-success" onclick="cambiarEstadoSol('${esc(s.id)}','ENTREGADA')">Entregar</button>
                            <button class="btn btn-sm btn-danger" onclick="cambiarEstadoSol('${esc(s.id)}','RECHAZADA')">Rechazar</button>
                        </div>
                    ` : `<span class="muted">${s.estado === 'ENTREGADA' ? 'Completada' : 'Sin acciones'}</span>`}
                </td>
            </tr>
        `).join("");
    } catch (err) {
        showToast(err.message, err.sugerencia, true);
    }
}

function renderEstadoSolBadge(est) {
    if (est === "ENTREGADA") return `<span class="badge b-ok">ENTREGADA</span>`;
    if (est === "APROBADA") return `<span class="badge b-info">APROBADA</span>`;
    if (est === "RECHAZADA") return `<span class="badge b-danger">RECHAZADA</span>`;
    return `<span class="badge b-warn">PENDIENTE</span>`;
}

async function cambiarEstadoSol(id, estado) {
    try {
        await api(`/api/solicitudes/${id}/estado`, { method: "PUT", body: { estado } });
        showToast(estado === "ENTREGADA"
            ? "Solicitud entregada y stock descontado automáticamente."
            : `Solicitud marcada como ${estado}.`);
        await cargarTodo();
    } catch (err) {
        showToast(err.message, err.sugerencia, true);
    }
}

// REPORTES, DISCREPANCIAS Y CSV (RF-07)
function descargarCsv(tipo) {
    window.location.href = `/api/reportes/csv/${tipo}?token=${encodeURIComponent(authToken)}`;
}

document.getElementById("discrepancia-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    try {
        const payload = {
            materialId: document.getElementById("disc-material").value,
            stockFisico: Number(document.getElementById("disc-fisico").value),
            observaciones: document.getElementById("disc-obs").value.trim(),
            aplicarAjuste: document.getElementById("disc-ajustar").checked
        };
        const res = await api("/api/discrepancias", { method: "POST", body: payload });
        showToast(`Discrepancia ${res.id} registrada (${res.estado}).`);
        document.getElementById("disc-fisico").value = "";
        document.getElementById("disc-obs").value = "";
        document.getElementById("disc-ajustar").checked = false;
        await cargarTodo();
    } catch (err) {
        showToast(err.message, err.sugerencia, true);
    }
});

async function cargarDiscrepancias() {
    try {
        const data = await api("/api/discrepancias");
        const items = data.items || [];
        const tbody = document.getElementById("disc-table-body");
        if (!items.length) {
            tbody.innerHTML = `<tr><td colspan="9" class="muted">No hay discrepancias registradas.</td></tr>`;
            return;
        }
        tbody.innerHTML = items.map(d => `
            <tr>
                <td><strong>${esc(d.id)}</strong></td>
                <td>${esc(d.fechaHora)}</td>
                <td><strong>${esc(d.materialCodigo)}</strong><div class="muted">${esc(d.materialNombre)}</div></td>
                <td>Sist: ${numFmt(d.stockSistema)} / Fís: ${numFmt(d.stockFisico)}</td>
                <td><strong style="color:${d.diferencia < 0 ? '#dc2626' : '#16a34a'}">${d.diferencia > 0 ? '+' : ''}${numFmt(d.diferencia)}</strong></td>
                <td>${esc(d.reportadoPorNombre)}</td>
                <td>${esc(d.observaciones)}<div class="muted">${esc(d.resolucion)}</div></td>
                <td><span class="badge ${d.estado === 'RESUELTA' ? 'b-ok' : 'b-warn'}">${esc(d.estado)}</span></td>
                <td>
                    ${d.estado === 'ABIERTA' && currentUser.puedeRegistrarMovimientos
                        ? `<button class="btn btn-sm btn-primary" onclick="resolverDiscrepancia('${esc(d.id)}')">Ajustar y Resolver</button>`
                        : `<span class="muted">-</span>`}
                </td>
            </tr>
        `).join("");
    } catch (err) {
        showToast(err.message, err.sugerencia, true);
    }
}

async function resolverDiscrepancia(id) {
    try {
        await api(`/api/discrepancias/${id}/resolver`, {
            method: "PUT",
            body: { aplicarAjuste: true, resolucion: "Ajustado tras verificación física en almacén" }
        });
        showToast("Discrepancia resuelta y stock actualizado.");
        await cargarTodo();
    } catch (err) {
        showToast(err.message, err.sugerencia, true);
    }
}

// SEGURIDAD Y AUDITORÍA (RNF-06, RNF-07)
document.getElementById("usuario-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    try {
        const payload = {
            username: document.getElementById("usr-username").value.trim(),
            nombreCompleto: document.getElementById("usr-nombre").value.trim(),
            rol: document.getElementById("usr-rol").value,
            password: document.getElementById("usr-password").value
        };
        const u = await api("/api/usuarios", { method: "POST", body: payload });
        showToast(`Usuario ${u.username} creado correctamente.`);
        document.getElementById("usuario-form").reset();
        await cargarSeguridad();
    } catch (err) {
        showToast(err.message, err.sugerencia, true);
    }
});

document.getElementById("aud-filter-tipo").addEventListener("change", cargarSeguridad);

async function cargarSeguridad() {
    if (!currentUser?.esPrivilegiado) return;
    try {
        const tipoAud = encodeURIComponent(document.getElementById("aud-filter-tipo").value);
        const [usrs, auds] = await Promise.all([
            api("/api/usuarios"),
            api(`/api/auditoria?tipo=${tipoAud}`)
        ]);

        document.getElementById("usr-table-body").innerHTML = (usrs.items || []).map(u => `
            <tr>
                <td>${esc(u.id)}</td>
                <td><strong>${esc(u.username)}</strong></td>
                <td>${esc(u.nombreCompleto)}</td>
                <td>${esc(u.departamento)}</td>
                <td><span class="badge b-info">${esc(u.rol)}</span></td>
                <td>${esc(u.ultimoAcceso || "Sin accesos")}</td>
                <td>${u.bloqueado
                    ? `<span class="badge b-danger">BLOQUEADO</span>`
                    : (u.activo ? `<span class="badge b-ok">ACTIVO</span>` : `<span class="badge b-warn">INACTIVO</span>`)}</td>
                <td>
                    ${u.id !== currentUser.id
                        ? `<button class="btn btn-sm ${u.activo && !u.bloqueado ? 'btn-danger' : 'btn-success'}"
                            onclick="toggleEstadoUsuario('${esc(u.id)}', ${!(u.activo && !u.bloqueado)})">
                            ${u.activo && !u.bloqueado ? 'Desactivar' : 'Activar/Desbloquear'}
                           </button>`
                        : `<span class="muted">Sesión actual</span>`}
                </td>
            </tr>
        `).join("");

        document.getElementById("aud-table-body").innerHTML = (auds.items || []).map(a => `
            <tr>
                <td>${esc(a.id)}</td>
                <td>${esc(a.fechaHora)}</td>
                <td><strong>${esc(a.username)}</strong></td>
                <td>${esc(a.rol)}</td>
                <td><code>${esc(a.tipoEvento)}</code></td>
                <td><span class="badge ${a.exitoso ? 'b-ok' : 'b-danger'}">${a.exitoso ? 'ÉXITO' : 'FALLO'}</span></td>
                <td>${esc(a.ipOrigen)}</td>
                <td>${esc(a.detalle)}</td>
            </tr>
        `).join("");
    } catch (err) {
        showToast(err.message, err.sugerencia, true);
    }
}

async function toggleEstadoUsuario(id, activar) {
    try {
        await api(`/api/usuarios/${id}/estado`, { method: "PUT", body: { activo: activar } });
        showToast(activar ? "Usuario activado/desbloqueado." : "Usuario desactivado.");
        await cargarSeguridad();
    } catch (err) {
        showToast(err.message, err.sugerencia, true);
    }
}

initSession();
