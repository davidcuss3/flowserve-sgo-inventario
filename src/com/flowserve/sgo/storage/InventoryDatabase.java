package com.flowserve.sgo.storage;

import com.flowserve.sgo.model.*;
import com.flowserve.sgo.security.PasswordService;
import com.flowserve.sgo.web.FriendlyException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Consumer;

/**
 * Base de datos central concurrente y persistente del SGO FlowServe.
 * Soporta múltiples usuarios concurrentes (RNF-05) mediante ReentrantReadWriteLock
 * y persistencia atómica en disco.
 */
public class InventoryDatabase {
    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final long LOCKOUT_MS = 5 * 60 * 1000L;

    private final Path dbFile;
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock(true);
    private final List<Consumer<String>> changeListeners = new CopyOnWriteArrayList<>();

    private final Map<String, Material> materiales = new LinkedHashMap<>();
    private final List<Movimiento> movimientos = new ArrayList<>();
    private final List<Solicitud> solicitudes = new ArrayList<>();
    private final List<Discrepancia> discrepancias = new ArrayList<>();
    private final Map<String, Usuario> usuarios = new LinkedHashMap<>();
    private final List<AuditoriaAcceso> auditorias = new ArrayList<>();

    private int seqMaterial = 1;
    private int seqMovimiento = 1;
    private int seqSolicitud = 1;
    private int seqDiscrepancia = 1;
    private int seqUsuario = 1;
    private int seqAuditoria = 1;

    public InventoryDatabase(Path dbFile) {
        this.dbFile = dbFile;
        cargarOInicializar();
    }

    public void addChangeListener(Consumer<String> listener) {
        changeListeners.add(listener);
    }

    public void removeChangeListener(Consumer<String> listener) {
        changeListeners.remove(listener);
    }

    private void notifyChange(String eventType) {
        for (Consumer<String> listener : changeListeners) {
            try {
                listener.accept(eventType);
            } catch (Exception ignored) {
            }
        }
    }

    private String nowStr() {
        return LocalDateTime.now().format(TS_FMT);
    }

    private void cargarOInicializar() {
        lock.writeLock().lock();
        try {
            if (Files.exists(dbFile)) {
                String json = Files.readString(dbFile, StandardCharsets.UTF_8);
                cargarDesdeJson(json);
            } else {
                inicializarDatosFlowServe();
                guardarSinLock();
            }
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo inicializar la base de datos en " + dbFile, e);
        } finally {
            lock.writeLock().unlock();
        }
    }

    @SuppressWarnings("unchecked")
    private void cargarDesdeJson(String json) {
        Map<String, Object> root = JsonUtil.parseObject(json);
        seqMaterial = JsonUtil.getInt(root, "seqMaterial", 1);
        seqMovimiento = JsonUtil.getInt(root, "seqMovimiento", 1);
        seqSolicitud = JsonUtil.getInt(root, "seqSolicitud", 1);
        seqDiscrepancia = JsonUtil.getInt(root, "seqDiscrepancia", 1);
        seqUsuario = JsonUtil.getInt(root, "seqUsuario", 1);
        seqAuditoria = JsonUtil.getInt(root, "seqAuditoria", 1);

        materiales.clear();
        Object matsObj = root.get("materiales");
        if (matsObj instanceof List<?> list) {
            for (Object item : list) {
                Map<String, Object> m = (Map<String, Object>) item;
                Material mat = new Material();
                mat.id = JsonUtil.getString(m, "id", "");
                mat.codigo = JsonUtil.getString(m, "codigo", "");
                mat.nombre = JsonUtil.getString(m, "nombre", "");
                mat.descripcion = JsonUtil.getString(m, "descripcion", "");
                mat.categoria = JsonUtil.getString(m, "categoria", "");
                mat.planta = JsonUtil.getString(m, "planta", "");
                mat.ubicacion = JsonUtil.getString(m, "ubicacion", "");
                mat.unidad = JsonUtil.getString(m, "unidad", "pz");
                mat.stockActual = JsonUtil.getDouble(m, "stockActual", 0);
                mat.stockMinimo = JsonUtil.getDouble(m, "stockMinimo", 0);
                mat.costoUnitario = JsonUtil.getDouble(m, "costoUnitario", 0);
                mat.proveedor = JsonUtil.getString(m, "proveedor", "");
                mat.activo = JsonUtil.getBoolean(m, "activo", true);
                mat.fechaActualizacion = JsonUtil.getString(m, "fechaActualizacion", "");
                materiales.put(mat.id, mat);
            }
        }

        movimientos.clear();
        Object movsObj = root.get("movimientos");
        if (movsObj instanceof List<?> list) {
            for (Object item : list) {
                Map<String, Object> m = (Map<String, Object>) item;
                Movimiento mov = new Movimiento();
                mov.id = JsonUtil.getString(m, "id", "");
                mov.fechaHora = JsonUtil.getString(m, "fechaHora", "");
                mov.materialId = JsonUtil.getString(m, "materialId", "");
                mov.materialCodigo = JsonUtil.getString(m, "materialCodigo", "");
                mov.materialNombre = JsonUtil.getString(m, "materialNombre", "");
                mov.tipo = JsonUtil.getString(m, "tipo", "");
                mov.cantidad = JsonUtil.getDouble(m, "cantidad", 0);
                mov.stockAnterior = JsonUtil.getDouble(m, "stockAnterior", 0);
                mov.stockNuevo = JsonUtil.getDouble(m, "stockNuevo", 0);
                mov.operadorId = JsonUtil.getString(m, "operadorId", "");
                mov.operadorUsuario = JsonUtil.getString(m, "operadorUsuario", "");
                mov.operadorNombre = JsonUtil.getString(m, "operadorNombre", "");
                mov.departamento = JsonUtil.getString(m, "departamento", "");
                mov.motivo = JsonUtil.getString(m, "motivo", "");
                mov.referencia = JsonUtil.getString(m, "referencia", "");
                movimientos.add(mov);
            }
        }

        solicitudes.clear();
        Object solsObj = root.get("solicitudes");
        if (solsObj instanceof List<?> list) {
            for (Object item : list) {
                Map<String, Object> m = (Map<String, Object>) item;
                Solicitud s = new Solicitud();
                s.id = JsonUtil.getString(m, "id", "");
                s.folio = JsonUtil.getString(m, "folio", "");
                s.materialId = JsonUtil.getString(m, "materialId", "");
                s.materialCodigo = JsonUtil.getString(m, "materialCodigo", "");
                s.materialNombre = JsonUtil.getString(m, "materialNombre", "");
                s.cantidadSolicitada = JsonUtil.getDouble(m, "cantidadSolicitada", 0);
                s.unidad = JsonUtil.getString(m, "unidad", "pz");
                s.solicitanteId = JsonUtil.getString(m, "solicitanteId", "");
                s.solicitanteNombre = JsonUtil.getString(m, "solicitanteNombre", "");
                s.departamento = JsonUtil.getString(m, "departamento", "");
                s.prioridad = JsonUtil.getString(m, "prioridad", "MEDIA");
                s.estado = JsonUtil.getString(m, "estado", "PENDIENTE");
                s.fechaCreacion = JsonUtil.getString(m, "fechaCreacion", "");
                s.fechaActualizacion = JsonUtil.getString(m, "fechaActualizacion", "");
                s.notas = JsonUtil.getString(m, "notas", "");
                s.atendidoPor = JsonUtil.getString(m, "atendidoPor", "");
                solicitudes.add(s);
            }
        }

        discrepancias.clear();
        Object discObj = root.get("discrepancias");
        if (discObj instanceof List<?> list) {
            for (Object item : list) {
                Map<String, Object> m = (Map<String, Object>) item;
                Discrepancia d = new Discrepancia();
                d.id = JsonUtil.getString(m, "id", "");
                d.fechaHora = JsonUtil.getString(m, "fechaHora", "");
                d.materialId = JsonUtil.getString(m, "materialId", "");
                d.materialCodigo = JsonUtil.getString(m, "materialCodigo", "");
                d.materialNombre = JsonUtil.getString(m, "materialNombre", "");
                d.stockSistema = JsonUtil.getDouble(m, "stockSistema", 0);
                d.stockFisico = JsonUtil.getDouble(m, "stockFisico", 0);
                d.diferencia = JsonUtil.getDouble(m, "diferencia", 0);
                d.reportadoPorId = JsonUtil.getString(m, "reportadoPorId", "");
                d.reportadoPorNombre = JsonUtil.getString(m, "reportadoPorNombre", "");
                d.observaciones = JsonUtil.getString(m, "observaciones", "");
                d.estado = JsonUtil.getString(m, "estado", "ABIERTA");
                d.resolucion = JsonUtil.getString(m, "resolucion", "");
                d.fechaResolucion = JsonUtil.getString(m, "fechaResolucion", "");
                discrepancias.add(d);
            }
        }

        usuarios.clear();
        Object usrObj = root.get("usuarios");
        if (usrObj instanceof List<?> list) {
            for (Object item : list) {
                Map<String, Object> m = (Map<String, Object>) item;
                Usuario u = new Usuario();
                u.id = JsonUtil.getString(m, "id", "");
                u.username = JsonUtil.getString(m, "username", "");
                u.nombreCompleto = JsonUtil.getString(m, "nombreCompleto", "");
                u.rol = JsonUtil.getString(m, "rol", "MANUFACTURA");
                u.departamento = JsonUtil.getString(m, "departamento", "");
                u.passwordHash = JsonUtil.getString(m, "passwordHash", "");
                u.salt = JsonUtil.getString(m, "salt", "");
                u.activo = JsonUtil.getBoolean(m, "activo", true);
                u.intentosFallidos = JsonUtil.getInt(m, "intentosFallidos", 0);
                u.bloqueadoHastaEpochMs = JsonUtil.getLong(m, "bloqueadoHastaEpochMs", 0L);
                u.ultimoAcceso = JsonUtil.getString(m, "ultimoAcceso", "");
                u.fechaCreacion = JsonUtil.getString(m, "fechaCreacion", "");
                usuarios.put(u.id, u);
            }
        }

        auditorias.clear();
        Object audObj = root.get("auditorias");
        if (audObj instanceof List<?> list) {
            for (Object item : list) {
                Map<String, Object> m = (Map<String, Object>) item;
                AuditoriaAcceso a = new AuditoriaAcceso();
                a.id = JsonUtil.getString(m, "id", "");
                a.fechaHora = JsonUtil.getString(m, "fechaHora", "");
                a.username = JsonUtil.getString(m, "username", "");
                a.usuarioId = JsonUtil.getString(m, "usuarioId", "");
                a.rol = JsonUtil.getString(m, "rol", "");
                a.tipoEvento = JsonUtil.getString(m, "tipoEvento", "");
                a. exitoso = JsonUtil.getBoolean(m, "exitoso", true);
                a.detalle = JsonUtil.getString(m, "detalle", "");
                a.ipOrigen = JsonUtil.getString(m, "ipOrigen", "");
                auditorias.add(a);
            }
        }
    }

    private void guardarSinLock() {
        try {
            if (dbFile.getParent() != null) {
                Files.createDirectories(dbFile.getParent());
            }
            Map<String, Object> root = new LinkedHashMap<>();
            root.put("seqMaterial", seqMaterial);
            root.put("seqMovimiento", seqMovimiento);
            root.put("seqSolicitud", seqSolicitud);
            root.put("seqDiscrepancia", seqDiscrepancia);
            root.put("seqUsuario", seqUsuario);
            root.put("seqAuditoria", seqAuditoria);

            root.put("materiales", materiales.values().stream().map(this::materialToMap).toList());
            root.put("movimientos", movimientos.stream().map(this::movimientoToMap).toList());
            root.put("solicitudes", solicitudes.stream().map(this::solicitudToMap).toList());
            root.put("discrepancias", discrepancias.stream().map(this::discrepanciaToMap).toList());
            root.put("usuarios", usuarios.values().stream().map(this::usuarioPersistMap).toList());
            root.put("auditorias", auditorias.stream().map(this::auditoriaToMap).toList());

            Path tmp = dbFile.resolveSibling(dbFile.getFileName() + ".tmp");
            Files.writeString(tmp, JsonUtil.stringifyPretty(root), StandardCharsets.UTF_8);
            Files.move(tmp, dbFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            try {
                Path tmp = dbFile.resolveSibling(dbFile.getFileName() + ".tmp");
                if (Files.exists(tmp)) {
                    Files.move(tmp, dbFile, StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException ex) {
                throw new IllegalStateException("Error al guardar base de datos en disco", ex);
            }
        }
    }

    private void inicializarDatosFlowServe() {
        String now = nowStr();

        // Usuarios representativos de los 5 departamentos + Almacén (contraseñas cumplen RNF-06)
        seedUser("admin.it", "Kevin David Jacobo Oviedo", "ADMIN_IT", "IT", "Admin@2026");
        seedUser("almacen.norte", "Carlos Mendoza Ruiz", "OPERADOR_ALMACEN", "Manufactura", "Almacen@2026");
        seedUser("mfg.linea1", "Laura Jiménez Torres", "MANUFACTURA", "Manufactura", "Manuf@2026");
        seedUser("finanzas.cdmx", "Roberto Sánchez Vega", "FINANZAS", "Finanzas", "Finan@2026");
        seedUser("calidad.qa", "Sofía Morales Díaz", "CALIDAD", "Calidad", "Calid@2026");
        seedUser("ventas.centro", "Alejandro Herrera Cruz", "VENTAS", "Ventas", "Ventas@2026");

        // Materiales industriales de bombas y manejo de fluidos (Planta Norte 1 y 2 CDMX)
        seedMaterial("FS-SM-001", "Sello Mecánico Cartucho 2.5\"", "Sello mecánico doble balanceado carburo de silicio para bombas centrífugas", "Sellos Mecánicos", "Planta Norte 1", "Pasillo A-01", "pz", 24, 10, 4850.00, "FlowServe Sealing Div.", now);
        seedMaterial("FS-IMP-014", "Impulsor Bronce 8\" API-610", "Impulsor cerrado balanceado dinámicamente para bomba de proceso Pemex", "Impulsores", "Planta Norte 1", "Pasillo B-03", "pz", 12, 6, 12400.00, "Fundición Industrial MX", now);
        seedMaterial("FS-ROD-208", "Rodamiento SKF 7310 BECBP", "Rodamiento de bolas de contacto angular 40 grados para eje principal", "Rodamientos", "Planta Norte 1", "Pasillo C-02", "pz", 8, 12, 1950.00, "SKF México", now);
        seedMaterial("FS-EMP-042", "Empaquetadura Grafito 1/2\"", "Rollo de empaquetadura trenzada de grafito flexible alta temperatura", "Empaques y Juntas", "Planta Norte 2", "Pasillo A-04", "m", 65, 25, 320.00, "Garlock de México", now);
        seedMaterial("FS-EJE-109", "Eje Acero Inox 316L Ø45mm", "Eje maquinado de precisión para bomba horizontal ANSI B73.1", "Ejes y Flechas", "Planta Norte 2", "Pasillo D-01", "pz", 5, 4, 8900.00, "Aceros Especiales Norte", now);
        seedMaterial("FS-VAL-301", "Válvula Check Acero Inox 3\"", "Válvula de retención bridada clase 300 para línea de descarga", "Válvulas", "Planta Norte 1", "Pasillo E-02", "pz", 18, 5, 6750.00, "FlowServe Flow Control", now);
        seedMaterial("FS-LUB-088", "Aceite Sintético ISO VG 68", "Lubricante sintético para cajas de rodamientos de alta velocidad", "Lubricantes", "Planta Norte 2", "Zona Químicos-01", "L", 140, 60, 215.00, "Mobil Industrial", now);
        seedMaterial("FS-TOR-512", "Espárrago B7 5/8\" x 4\" c/tuerca", "Juego de espárrago alta resistencia ASTM A193 B7 para bridas", "Ferretería Industrial", "Planta Norte 1", "Pasillo F-05", "juego", 0, 30, 85.00, "Tornillería Vallejo", now);
        seedMaterial("FS-CAS-019", "Carcasa Voluta Hierro Dúctil", "Carcasa fundida para bomba centrífuga 4x3-10 línea FEMSA", "Carcasas", "Planta Norte 2", "Patio Carga-02", "pz", 4, 2, 18500.00, "Fundición Industrial MX", now);
        seedMaterial("FS-SEN-077", "Sensor de Vibración Triaxial", "Transductor piezoeléctrico 4-20mA para monitoreo de condición", "Instrumentación", "Planta Norte 1", "Gaveta IT/QA-01", "pz", 9, 4, 5400.00, "Emerson Process MX", now);

        // Movimientos iniciales de ejemplo
        Usuario almacen = usuarios.values().stream()
                .filter(u -> "almacen.norte".equals(u.username)).findFirst().orElseThrow();
        Material sello = buscarPorCodigoSinLock("FS-SM-001");
        registrarMovimientoInterno(almacen, sello, "ENTRADA", 10, 14, 24, "Reposición semanal de stock", "OC-45019", now);
        Material rod = buscarPorCodigoSinLock("FS-ROD-208");
        registrarMovimientoInterno(almacen, rod, "SALIDA", 6, 14, 8, "Armado de bomba orden Pemex-902", "OT-1182", now);

        // Solicitud de Manufactura inicial
        Usuario mfg = usuarios.values().stream()
                .filter(u -> "mfg.linea1".equals(u.username)).findFirst().orElseThrow();
        Solicitud sol = new Solicitud();
        sol.id = nextSolicitudId();
        sol.folio = "SOL-0001";
        sol.materialId = rod.id;
        sol.materialCodigo = rod.codigo;
        sol.materialNombre = rod.nombre;
        sol.cantidadSolicitada = 4;
        sol.unidad = rod.unidad;
        sol.solicitanteId = mfg.id;
        sol.solicitanteNombre = mfg.nombreCompleto;
        sol.departamento = mfg.departamento;
        sol.prioridad = "ALTA";
        sol.estado = "PENDIENTE";
        sol.fechaCreacion = now;
        sol.fechaActualizacion = now;
        sol.notas = "Requerido urgente para línea de ensamble 2 (Planta Norte 1)";
        sol.atendidoPor = "";
        solicitudes.add(sol);

        // Discrepancia inicial de ejemplo
        Discrepancia disc = new Discrepancia();
        disc.id = nextDiscrepanciaId();
        disc.fechaHora = now;
        disc.materialId = rod.id;
        disc.materialCodigo = rod.codigo;
        disc.materialNombre = rod.nombre;
        disc.stockSistema = 10;
        disc.stockFisico = 8;
        disc.diferencia = -2;
        disc.reportadoPorId = almacen.id;
        disc.reportadoPorNombre = almacen.nombreCompleto;
        disc.observaciones = "Conteo físico detectó 2 piezas menos previo a migración desde Excel";
        disc.estado = "ABIERTA";
        disc.resolucion = "";
        disc.fechaResolucion = "";
        discrepancias.add(disc);
    }

    private void seedUser(String username, String nombre, String rol, String depto, String rawPass) {
        Usuario u = new Usuario();
        u.id = nextUsuarioId();
        u.username = username;
        u.nombreCompleto = nombre;
        u.rol = rol;
        u.departamento = depto;
        u.salt = PasswordService.generarSalt();
        u.passwordHash = PasswordService.hashPassword(rawPass, u.salt);
        u.activo = true;
        u.intentosFallidos = 0;
        u.bloqueadoHastaEpochMs = 0;
        u.ultimoAcceso = "";
        u.fechaCreacion = nowStr();
        usuarios.put(u.id, u);
    }

    private void seedMaterial(String codigo, String nombre, String desc, String cat, String planta,
                              String ubicacion, String unidad, double stock, double min,
                              double costo, String proveedor, String now) {
        Material m = new Material(nextMaterialId(), codigo, nombre, desc, cat, planta,
                ubicacion, unidad, stock, min, costo, proveedor, now);
        materiales.put(m.id, m);
    }

    private Material buscarPorCodigoSinLock(String codigo) {
        return materiales.values().stream()
                .filter(m -> m.codigo.equalsIgnoreCase(codigo))
                .findFirst().orElse(null);
    }

    private String nextMaterialId() { return "MAT-" + String.format("%04d", seqMaterial++); }
    private String nextMovimientoId() { return "MOV-" + String.format("%05d", seqMovimiento++); }
    private String nextSolicitudId() { return "SOL-" + String.format("%04d", seqSolicitud++); }
    private String nextDiscrepanciaId() { return "DISC-" + String.format("%04d", seqDiscrepancia++); }
    private String nextUsuarioId() { return "USR-" + String.format("%03d", seqUsuario++); }
    private String nextAuditoriaId() { return "AUD-" + String.format("%05d", seqAuditoria++); }

    // =========================================================================
    // AUTENTICACIÓN Y AUDITORÍA (RNF-06, RNF-07)
    // =========================================================================

    public Usuario autenticar(String username, String password, String ipOrigen) {
        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            throw new FriendlyException(
                    400,
                    "Debe ingresar su nombre de usuario y contraseña.",
                    "Sugerencia: Verifique que ambos campos estén completos antes de presionar 'Iniciar Sesión'."
            );
        }

        String normalizedUser = username.trim().toLowerCase(Locale.ROOT);
        lock.writeLock().lock();
        try {
            Usuario encontrado = usuarios.values().stream()
                    .filter(u -> u.username.equalsIgnoreCase(normalizedUser))
                    .findFirst().orElse(null);

            if (encontrado == null) {
                registrarAuditoriaSinLock(normalizedUser, "", "DESCONOCIDO", "LOGIN_FALLIDO",
                        false, "Intento de acceso con usuario inexistente", ipOrigen);
                guardarSinLock();
                throw new FriendlyException(
                        401,
                        "Usuario o contraseña incorrectos.",
                        "Sugerencia: Verifique su usuario institucional o contacte al departamento de IT."
                );
            }

            if (!encontrado.activo) {
                registrarAuditoriaSinLock(encontrado.username, encontrado.id, encontrado.rol,
                        "LOGIN_FALLIDO", false, "Intento de acceso con cuenta desactivada", ipOrigen);
                guardarSinLock();
                throw new FriendlyException(
                        403,
                        "Esta cuenta se encuentra desactivada.",
                        "Sugerencia: Solicite al administrador de IT la reactivación de su acceso."
                );
            }

            long nowMs = System.currentTimeMillis();
            if (encontrado.bloqueadoHastaEpochMs > nowMs) {
                long segRestantes = Math.max(1, (encontrado.bloqueadoHastaEpochMs - nowMs) / 1000);
                registrarAuditoriaSinLock(encontrado.username, encontrado.id, encontrado.rol,
                        "LOGIN_FALLIDO", false, "Intento de acceso mientras la cuenta está bloqueada", ipOrigen);
                guardarSinLock();
                throw new FriendlyException(
                        423,
                        "Cuenta bloqueada temporalmente por múltiples intentos fallidos.",
                        "Sugerencia: Espere " + segRestantes + " segundos o solicite desbloqueo al departamento de IT."
                );
            }

            boolean ok = PasswordService.verificarPassword(password, encontrado.salt, encontrado.passwordHash);
            if (!ok) {
                encontrado.intentosFallidos++;
                if (encontrado.intentosFallidos >= MAX_FAILED_ATTEMPTS) {
                    encontrado.bloqueadoHastaEpochMs = nowMs + LOCKOUT_MS;
                    encontrado.intentosFallidos = 0;
                    registrarAuditoriaSinLock(encontrado.username, encontrado.id, encontrado.rol,
                            "BLOQUEO_CUENTA", false,
                            "Cuenta bloqueada 5 minutos tras " + MAX_FAILED_ATTEMPTS + " intentos fallidos", ipOrigen);
                } else {
                    registrarAuditoriaSinLock(encontrado.username, encontrado.id, encontrado.rol,
                            "LOGIN_FALLIDO", false,
                            "Contraseña incorrecta (intento " + encontrado.intentosFallidos + " de " + MAX_FAILED_ATTEMPTS + ")",
                            ipOrigen);
                }
                guardarSinLock();
                throw new FriendlyException(
                        401,
                        "Usuario o contraseña incorrectos.",
                        "Sugerencia: Revise si tiene activada la tecla Bloq Mayús. Tras 5 intentos fallidos la cuenta se bloqueará 5 minutos."
                );
            }

            encontrado.intentosFallidos = 0;
            encontrado.bloqueadoHastaEpochMs = 0;
            encontrado.ultimoAcceso = nowStr();
            registrarAuditoriaSinLock(encontrado.username, encontrado.id, encontrado.rol,
                    "LOGIN_EXITOSO", true, "Inicio de sesión exitoso en SGO FlowServe", ipOrigen);
            guardarSinLock();
            return copiarUsuario(encontrado);
        } finally {
            lock.writeLock().unlock();
        }
    }

    public void registrarLogout(Usuario usuario, String ipOrigen) {
        if (usuario == null) {
            return;
        }
        lock.writeLock().lock();
        try {
            registrarAuditoriaSinLock(usuario.username, usuario.id, usuario.rol,
                    "LOGOUT", true, "Cierre de sesión voluntario", ipOrigen);
            guardarSinLock();
        } finally {
            lock.writeLock().unlock();
        }
    }

    public Usuario obtenerUsuarioPorId(String id) {
        lock.readLock().lock();
        try {
            Usuario u = usuarios.get(id);
            return u == null ? null : copiarUsuario(u);
        } finally {
            lock.readLock().unlock();
        }
    }

    public List<Map<String, Object>> listarUsuarios(Usuario actor) {
        requerirAdmin(actor);
        lock.readLock().lock();
        try {
            return usuarios.values().stream().map(this::usuarioPublicMap).toList();
        } finally {
            lock.readLock().unlock();
        }
    }

    public Map<String, Object> crearUsuario(Usuario actor, Map<String, Object> body, String ipOrigen) {
        requerirAdmin(actor);
        String username = JsonUtil.getString(body, "username", "").trim().toLowerCase(Locale.ROOT);
        String nombre = JsonUtil.getString(body, "nombreCompleto", "").trim();
        String rol = JsonUtil.getString(body, "rol", "").trim().toUpperCase(Locale.ROOT);
        String depto = JsonUtil.getString(body, "departamento", "").trim();
        String password = JsonUtil.getString(body, "password", "");

        if (username.length() < 4 || !username.matches("[a-z0-9._-]+")) {
            throw new FriendlyException(
                    400,
                    "El nombre de usuario '" + username + "' no es válido.",
                    "Sugerencia: Use al menos 4 caracteres usando solo letras minúsculas, números, puntos o guiones (ej. juan.perez)."
            );
        }
        if (nombre.isEmpty()) {
            throw new FriendlyException(400, "El nombre completo es obligatorio.",
                    "Sugerencia: Capture nombre y apellido del colaborador.");
        }
        if (!Set.of("ADMIN_IT", "OPERADOR_ALMACEN", "MANUFACTURA", "FINANZAS", "CALIDAD", "VENTAS").contains(rol)) {
            throw new FriendlyException(400, "Rol de usuario no reconocido: " + rol,
                    "Sugerencia: Seleccione uno de los roles permitidos (ADMIN_IT, OPERADOR_ALMACEN, MANUFACTURA, FINANZAS, CALIDAD o VENTAS).");
        }
        if (depto.isEmpty()) {
            depto = switch (rol) {
                case "ADMIN_IT" -> "IT";
                case "FINANZAS" -> "Finanzas";
                case "CALIDAD" -> "Calidad";
                case "VENTAS" -> "Ventas";
                default -> "Manufactura";
            };
        }
        PasswordService.validarComplejidad(password);

        lock.writeLock().lock();
        try {
            boolean existe = usuarios.values().stream().anyMatch(u -> u.username.equalsIgnoreCase(username));
            if (existe) {
                throw new FriendlyException(
                        409,
                        "El nombre de usuario '" + username + "' ya está registrado.",
                        "Sugerencia: Agregue una inicial o número de planta para diferenciarlo (ej. " + username + "2)."
                );
            }

            Usuario u = new Usuario();
            u.id = nextUsuarioId();
            u.username = username;
            u.nombreCompleto = nombre;
            u.rol = rol;
            u.departamento = depto;
            u.salt = PasswordService.generarSalt();
            u.passwordHash = PasswordService.hashPassword(password, u.salt);
            u.activo = true;
            u.fechaCreacion = nowStr();
            u.ultimoAcceso = "";
            usuarios.put(u.id, u);

            registrarAuditoriaSinLock(actor.username, actor.id, actor.rol, "CREACION_USUARIO",
                    true, "Usuario privilegiado '" + actor.username + "' creó la cuenta '" + u.username + "' con rol " + u.rol,
                    ipOrigen);
            guardarSinLock();
            return usuarioPublicMap(u);
        } finally {
            lock.writeLock().unlock();
        }
    }

    public Map<String, Object> cambiarEstadoUsuario(Usuario actor, String targetId, boolean activo, String ipOrigen) {
        requerirAdmin(actor);
        lock.writeLock().lock();
        try {
            Usuario u = usuarios.get(targetId);
            if (u == null) {
                throw new FriendlyException(404, "Usuario no encontrado.",
                        "Sugerencia: Actualice la lista de usuarios e intente de nuevo.");
            }
            if (u.id.equals(actor.id) && !activo) {
                throw new FriendlyException(400, "No puede desactivar su propia cuenta mientras está conectado.",
                        "Sugerencia: Si necesita desactivar esta cuenta, hágalo desde otra sesión de administrador IT.");
            }
            u.activo = activo;
            if (activo) {
                u.intentosFallidos = 0;
                u.bloqueadoHastaEpochMs = 0;
            }
            registrarAuditoriaSinLock(actor.username, actor.id, actor.rol, "CAMBIO_ESTADO_USUARIO",
                    true, (activo ? "Activó/Desbloqueó" : "Desactivó") + " la cuenta '" + u.username + "'",
                    ipOrigen);
            guardarSinLock();
            return usuarioPublicMap(u);
        } finally {
            lock.writeLock().unlock();
        }
    }

    public void cambiarPassword(Usuario actor, String targetId, String nuevaPassword, String ipOrigen) {
        if (!actor.esPrivilegiado() && !actor.id.equals(targetId)) {
            throw new FriendlyException(403, "No tiene permisos para cambiar la contraseña de otro usuario.",
                    "Sugerencia: Solo el departamento de IT puede restablecer contraseñas de terceros.");
        }
        PasswordService.validarComplejidad(nuevaPassword);

        lock.writeLock().lock();
        try {
            Usuario u = usuarios.get(targetId);
            if (u == null) {
                throw new FriendlyException(404, "Usuario no encontrado.",
                        "Sugerencia: Verifique el identificador del usuario.");
            }
            u.salt = PasswordService.generarSalt();
            u.passwordHash = PasswordService.hashPassword(nuevaPassword, u.salt);
            u.intentosFallidos = 0;
            u.bloqueadoHastaEpochMs = 0;
            registrarAuditoriaSinLock(actor.username, actor.id, actor.rol, "CAMBIO_PASSWORD",
                    true, "Contraseña actualizada para la cuenta '" + u.username + "'", ipOrigen);
            guardarSinLock();
        } finally {
            lock.writeLock().unlock();
        }
    }

    public List<Map<String, Object>> listarAuditorias(Usuario actor, String filtroTipo) {
        requerirAdmin(actor);
        lock.readLock().lock();
        try {
            List<Map<String, Object>> out = new ArrayList<>();
            for (int i = auditorias.size() - 1; i >= 0; i--) {
                AuditoriaAcceso a = auditorias.get(i);
                if (filtroTipo != null && !filtroTipo.isBlank() && !filtroTipo.equalsIgnoreCase("TODOS")
                        && !a.tipoEvento.equalsIgnoreCase(filtroTipo)) {
                    continue;
                }
                out.add(auditoriaToMap(a));
            }
            return out;
        } finally {
            lock.readLock().unlock();
        }
    }

    private void registrarAuditoriaSinLock(String username, String usuarioId, String rol,
                                           String tipoEvento, boolean exitoso, String detalle, String ipOrigen) {
        AuditoriaAcceso a = new AuditoriaAcceso();
        a.id = nextAuditoriaId();
        a.fechaHora = nowStr();
        a.username = username;
        a.usuarioId = usuarioId;
        a.rol = rol;
        a.tipoEvento = tipoEvento;
        a.exitoso = exitoso;
        a.detalle = detalle;
        a.ipOrigen = ipOrigen == null ? "local" : ipOrigen;
        auditorias.add(a);
    }

    // =========================================================================
    // MATERIALES: CRUD Y BÚSQUEDA RÁPIDA (RF-01, RF-06, RF-08, RNF-04)
    // =========================================================================

    public List<Map<String, Object>> listarMateriales(String query, String categoria, String planta, String estadoStock) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        String cat = categoria == null ? "" : categoria.trim();
        String pl = planta == null ? "" : planta.trim();
        String est = estadoStock == null ? "" : estadoStock.trim().toUpperCase(Locale.ROOT);

        lock.readLock().lock();
        try {
            List<Map<String, Object>> result = new ArrayList<>();
            for (Material m : materiales.values()) {
                if (!m.activo) {
                    continue;
                }
                if (!q.isEmpty()) {
                    String haystack = (m.codigo + " " + m.nombre + " " + m.descripcion + " "
                            + m.categoria + " " + m.planta + " " + m.ubicacion + " " + m.proveedor)
                            .toLowerCase(Locale.ROOT);
                    if (!haystack.contains(q)) {
                        continue;
                    }
                }
                if (!cat.isEmpty() && !"TODAS".equalsIgnoreCase(cat) && !m.categoria.equalsIgnoreCase(cat)) {
                    continue;
                }
                if (!pl.isEmpty() && !"TODAS".equalsIgnoreCase(pl) && !m.planta.equalsIgnoreCase(pl)) {
                    continue;
                }
                if (!est.isEmpty() && !"TODOS".equalsIgnoreCase(est) && !m.getEstadoStock().equalsIgnoreCase(est)) {
                    continue;
                }
                result.add(materialToMap(m));
            }
            return result;
        } finally {
            lock.readLock().unlock();
        }
    }

    public Map<String, Object> crearMaterial(Usuario actor, Map<String, Object> body) {
        requerirPermisoCatalogo(actor);
        String codigo = JsonUtil.getString(body, "codigo", "").trim().toUpperCase(Locale.ROOT);
        String nombre = JsonUtil.getString(body, "nombre", "").trim();
        String desc = JsonUtil.getString(body, "descripcion", "").trim();
        String cat = JsonUtil.getString(body, "categoria", "General").trim();
        String planta = JsonUtil.getString(body, "planta", "Planta Norte 1").trim();
        String ubicacion = JsonUtil.getString(body, "ubicacion", "").trim();
        String unidad = JsonUtil.getString(body, "unidad", "pz").trim();
        double stockActual = JsonUtil.getDouble(body, "stockActual", 0);
        double stockMinimo = JsonUtil.getDouble(body, "stockMinimo", 0);
        double costoUnitario = JsonUtil.getDouble(body, "costoUnitario", 0);
        String proveedor = JsonUtil.getString(body, "proveedor", "").trim();

        validarDatosMaterial(codigo, nombre, stockActual, stockMinimo, costoUnitario);

        lock.writeLock().lock();
        try {
            boolean duplicado = materiales.values().stream()
                    .anyMatch(m -> m.activo && m.codigo.equalsIgnoreCase(codigo));
            if (duplicado) {
                throw new FriendlyException(
                        409,
                        "Ya existe un material registrado con el código '" + codigo + "'.",
                        "Sugerencia: Verifique en el buscador si el material ya existe o utilice un código SKU único."
                );
            }

            String now = nowStr();
            Material m = new Material(nextMaterialId(), codigo, nombre, desc, cat, planta,
                    ubicacion, unidad, stockActual, stockMinimo, costoUnitario, proveedor, now);
            materiales.put(m.id, m);

            if (stockActual > 0) {
                registrarMovimientoInterno(actor, m, "ENTRADA", stockActual, 0, stockActual,
                        "Alta inicial de material en catálogo", "ALTA-" + m.codigo, now);
            }

            if (actor.esPrivilegiado()) {
                registrarAuditoriaSinLock(actor.username, actor.id, actor.rol, "OPERACION_PRIVILEGIADA",
                        true, "Creó material " + m.codigo + " (" + m.nombre + ")", "sistema");
            }
            guardarSinLock();
            notifyChange("MATERIAL_ACTUALIZADO");
            return materialToMap(m);
        } finally {
            lock.writeLock().unlock();
        }
    }

    public Map<String, Object> actualizarMaterial(Usuario actor, String id, Map<String, Object> body) {
        requerirPermisoCatalogo(actor);
        lock.writeLock().lock();
        try {
            Material m = materiales.get(id);
            if (m == null || !m.activo) {
                throw new FriendlyException(404, "No se encontró el material solicitado.",
                        "Sugerencia: Actualice la tabla de inventario para ver los registros vigentes.");
            }

            String codigo = JsonUtil.getString(body, "codigo", m.codigo).trim().toUpperCase(Locale.ROOT);
            String nombre = JsonUtil.getString(body, "nombre", m.nombre).trim();
            double stockMinimo = JsonUtil.getDouble(body, "stockMinimo", m.stockMinimo);
            double costoUnitario = JsonUtil.getDouble(body, "costoUnitario", m.costoUnitario);

            validarDatosMaterial(codigo, nombre, m.stockActual, stockMinimo, costoUnitario);

            boolean duplicado = materiales.values().stream()
                    .anyMatch(other -> other.activo && !other.id.equals(id) && other.codigo.equalsIgnoreCase(codigo));
            if (duplicado) {
                throw new FriendlyException(409, "El código '" + codigo + "' ya pertenece a otro material.",
                        "Sugerencia: Mantenga un código SKU distinto para cada refacción.");
            }

            m.codigo = codigo;
            m.nombre = nombre;
            m.descripcion = JsonUtil.getString(body, "descripcion", m.descripcion).trim();
            m.categoria = JsonUtil.getString(body, "categoria", m.categoria).trim();
            m.planta = JsonUtil.getString(body, "planta", m.planta).trim();
            m.ubicacion = JsonUtil.getString(body, "ubicacion", m.ubicacion).trim();
            m.unidad = JsonUtil.getString(body, "unidad", m.unidad).trim();
            m.stockMinimo = stockMinimo;
            m.costoUnitario = costoUnitario;
            m.proveedor = JsonUtil.getString(body, "proveedor", m.proveedor).trim();
            m.fechaActualizacion = nowStr();

            guardarSinLock();
            notifyChange("MATERIAL_ACTUALIZADO");
            return materialToMap(m);
        } finally {
            lock.writeLock().unlock();
        }
    }

    public void eliminarMaterial(Usuario actor, String id) {
        requerirPermisoCatalogo(actor);
        lock.writeLock().lock();
        try {
            Material m = materiales.get(id);
            if (m == null || !m.activo) {
                throw new FriendlyException(404, "El material ya no existe o fue dado de baja.",
                        "Sugerencia: Recargue la vista de inventario.");
            }
            m.activo = false;
            m.fechaActualizacion = nowStr();
            if (actor.esPrivilegiado()) {
                registrarAuditoriaSinLock(actor.username, actor.id, actor.rol, "OPERACION_PRIVILEGIADA",
                        true, "Dio de baja material " + m.codigo + " (" + m.nombre + ")", "sistema");
            }
            guardarSinLock();
            notifyChange("MATERIAL_ACTUALIZADO");
        } finally {
            lock.writeLock().unlock();
        }
    }

    private void validarDatosMaterial(String codigo, String nombre, double stock, double min, double costo) {
        if (codigo.isEmpty()) {
            throw new FriendlyException(400, "El código SKU del material es obligatorio.",
                    "Sugerencia: Use el formato estándar de FlowServe, por ejemplo: FS-SM-002.");
        }
        if (nombre.isEmpty()) {
            throw new FriendlyException(400, "El nombre del material no puede estar vacío.",
                    "Sugerencia: Escriba un nombre descriptivo que permita identificar la pieza fácilmente.");
        }
        if (stock < 0 || min < 0 || costo < 0) {
            throw new FriendlyException(400, "Las cantidades de stock, mínimo y costo no pueden ser negativas.",
                    "Sugerencia: Verifique los valores numéricos e ingrese cifras mayores o iguales a cero.");
        }
    }

    // =========================================================================
    // MOVIMIENTOS EN TIEMPO REAL Y TRAZABILIDAD (RF-02, RF-03)
    // =========================================================================

    public Map<String, Object> registrarMovimiento(Usuario actor, Map<String, Object> body) {
        if (!actor.puedeRegistrarMovimientos()) {
            throw new FriendlyException(
                    403,
                    "Su rol (" + actor.rol + ") es de solo consulta para movimientos físicos de almacén.",
                    "Sugerencia: Si necesita material para producción, cree una solicitud en el módulo de Solicitudes."
            );
        }
        String materialId = JsonUtil.getString(body, "materialId", "").trim();
        String tipo = JsonUtil.getString(body, "tipo", "").trim().toUpperCase(Locale.ROOT);
        double cantidad = JsonUtil.getDouble(body, "cantidad", 0);
        String motivo = JsonUtil.getString(body, "motivo", "").trim();
        String referencia = JsonUtil.getString(body, "referencia", "").trim();

        if (!"ENTRADA".equals(tipo) && !"SALIDA".equals(tipo)) {
            throw new FriendlyException(400, "Tipo de movimiento inválido: '" + tipo + "'.",
                    "Sugerencia: Seleccione 'ENTRADA' para ingresos o 'SALIDA' para retiros de almacén.");
        }
        if (cantidad <= 0) {
            throw new FriendlyException(400, "La cantidad del movimiento debe ser mayor a cero.",
                    "Sugerencia: Ingrese una cantidad positiva para registrar el movimiento.");
        }
        if (motivo.isEmpty()) {
            throw new FriendlyException(400, "Debe indicar el motivo o destino del movimiento.",
                    "Sugerencia: Ejemplos válidos: 'Recepción proveedor', 'Consumo línea de ensamble', 'Mantenimiento bomba'.");
        }

        lock.writeLock().lock();
        try {
            Material m = materiales.get(materialId);
            if (m == null || !m.activo) {
                throw new FriendlyException(404, "El material seleccionado no existe o está inactivo.",
                        "Sugerencia: Busque nuevamente el material por su código SKU.");
            }

            double stockAnterior = m.stockActual;
            double stockNuevo;
            if ("ENTRADA".equals(tipo)) {
                stockNuevo = redondear2(stockAnterior + cantidad);
            } else {
                if (cantidad > stockAnterior) {
                    throw new FriendlyException(
                            400,
                            "Stock insuficiente para retirar " + formatearNum(cantidad) + " " + m.unidad
                                    + " de '" + m.nombre + "'. Stock disponible: " + formatearNum(stockAnterior) + " " + m.unidad + ".",
                            "Sugerencia: Ajuste la cantidad a retirar o realice un conteo físico en 'Discrepancias' si hay diferencia en almacén."
                    );
                }
                stockNuevo = redondear2(stockAnterior - cantidad);
            }

            String now = nowStr();
            m.stockActual = stockNuevo;
            m.fechaActualizacion = now;

            Movimiento mov = registrarMovimientoInterno(actor, m, tipo, cantidad, stockAnterior, stockNuevo,
                    motivo, referencia, now);
            guardarSinLock();
            notifyChange("MOVIMIENTO_REGISTRADO");
            return movimientoToMap(mov);
        } finally {
            lock.writeLock().unlock();
        }
    }

    private Movimiento registrarMovimientoInterno(Usuario actor, Material m, String tipo, double cantidad,
                                                  double stockAnterior, double stockNuevo,
                                                  String motivo, String referencia, String now) {
        Movimiento mov = new Movimiento();
        mov.id = nextMovimientoId();
        mov.fechaHora = now;
        mov.materialId = m.id;
        mov.materialCodigo = m.codigo;
        mov.materialNombre = m.nombre;
        mov.tipo = tipo;
        mov.cantidad = redondear2(cantidad);
        mov.stockAnterior = redondear2(stockAnterior);
        mov.stockNuevo = redondear2(stockNuevo);
        mov.operadorId = actor.id;
        mov.operadorUsuario = actor.username;
        mov.operadorNombre = actor.nombreCompleto;
        mov.departamento = actor.departamento;
        mov.motivo = motivo;
        mov.referencia = referencia;
        movimientos.add(mov);
        return mov;
    }

    public List<Map<String, Object>> listarMovimientos(String materialId, String tipo, String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        lock.readLock().lock();
        try {
            List<Map<String, Object>> result = new ArrayList<>();
            for (int i = movimientos.size() - 1; i >= 0; i--) {
                Movimiento mv = movimientos.get(i);
                if (materialId != null && !materialId.isBlank() && !mv.materialId.equals(materialId)) {
                    continue;
                }
                if (tipo != null && !tipo.isBlank() && !"TODOS".equalsIgnoreCase(tipo) && !mv.tipo.equalsIgnoreCase(tipo)) {
                    continue;
                }
                if (!q.isEmpty()) {
                    String text = (mv.materialCodigo + " " + mv.materialNombre + " " + mv.operadorNombre
                            + " " + mv.operadorUsuario + " " + mv.motivo + " " + mv.referencia).toLowerCase(Locale.ROOT);
                    if (!text.contains(q)) {
                        continue;
                    }
                }
                result.add(movimientoToMap(mv));
            }
            return result;
        } finally {
            lock.readLock().unlock();
        }
    }

    // =========================================================================
    // MÓDULO DE SOLICITUDES INTERNAS (RF-05)
    // =========================================================================

    public Map<String, Object> crearSolicitud(Usuario actor, Map<String, Object> body) {
        if (!actor.puedeCrearSolicitudes()) {
            throw new FriendlyException(
                    403,
                    "Su rol (" + actor.rol + ") no genera solicitudes de material de manufactura.",
                    "Sugerencia: Utilice el módulo de Consulta de Stock o Reportes para visualizar existencias."
            );
        }
        String materialId = JsonUtil.getString(body, "materialId", "").trim();
        double cantidad = JsonUtil.getDouble(body, "cantidadSolicitada", 0);
        String prioridad = JsonUtil.getString(body, "prioridad", "MEDIA").trim().toUpperCase(Locale.ROOT);
        String notas = JsonUtil.getString(body, "notas", "").trim();

        if (cantidad <= 0) {
            throw new FriendlyException(400, "La cantidad solicitada debe ser mayor a cero.",
                    "Sugerencia: Especifique cuántas unidades necesita el área de Manufactura.");
        }
        if (!Set.of("ALTA", "MEDIA", "BAJA").contains(prioridad)) {
            prioridad = "MEDIA";
        }

        lock.writeLock().lock();
        try {
            Material m = materiales.get(materialId);
            if (m == null || !m.activo) {
                throw new FriendlyException(404, "Material no encontrado.",
                        "Sugerencia: Seleccione un material válido del catálogo.");
            }
            String now = nowStr();
            Solicitud s = new Solicitud();
            s.id = nextSolicitudId();
            s.folio = s.id;
            s.materialId = m.id;
            s.materialCodigo = m.codigo;
            s.materialNombre = m.nombre;
            s.cantidadSolicitada = redondear2(cantidad);
            s.unidad = m.unidad;
            s.solicitanteId = actor.id;
            s.solicitanteNombre = actor.nombreCompleto;
            s.departamento = actor.departamento;
            s.prioridad = prioridad;
            s.estado = "PENDIENTE";
            s.fechaCreacion = now;
            s.fechaActualizacion = now;
            s.notas = notas;
            s.atendidoPor = "";
            solicitudes.add(s);

            guardarSinLock();
            notifyChange("SOLICITUD_ACTUALIZADA");
            return solicitudToMap(s);
        } finally {
            lock.writeLock().unlock();
        }
    }

    public Map<String, Object> actualizarEstadoSolicitud(Usuario actor, String solicitudId, Map<String, Object> body) {
        if (!actor.puedeAtenderSolicitudes()) {
            throw new FriendlyException(
                    403,
                    "Solo personal de Almacén o IT puede aprobar, entregar o rechazar solicitudes.",
                    "Sugerencia: Si desea crear una nueva solicitud, utilice el botón 'Nueva Solicitud'."
            );
        }
        String nuevoEstado = JsonUtil.getString(body, "estado", "").trim().toUpperCase(Locale.ROOT);
        String notas = JsonUtil.getString(body, "notas", "").trim();

        if (!Set.of("APROBADA", "ENTREGADA", "RECHAZADA").contains(nuevoEstado)) {
            throw new FriendlyException(400, "Estado de solicitud inválido: '" + nuevoEstado + "'.",
                    "Sugerencia: Las transiciones válidas son APROBADA, ENTREGADA o RECHAZADA.");
        }

        lock.writeLock().lock();
        try {
            Solicitud s = solicitudes.stream().filter(x -> x.id.equals(solicitudId)).findFirst().orElse(null);
            if (s == null) {
                throw new FriendlyException(404, "Solicitud no encontrada.",
                        "Sugerencia: Actualice el listado de solicitudes.");
            }
            if ("ENTREGADA".equals(s.estado) || "RECHAZADA".equals(s.estado)) {
                throw new FriendlyException(400, "La solicitud " + s.folio + " ya fue cerrada en estado " + s.estado + ".",
                        "Sugerencia: Cree una nueva solicitud si requiere material adicional.");
            }

            String now = nowStr();
            if ("ENTREGADA".equals(nuevoEstado)) {
                Material m = materiales.get(s.materialId);
                if (m == null || !m.activo) {
                    throw new FriendlyException(404, "El material asociado ya no está activo.",
                            "Sugerencia: Verifique el catálogo antes de entregar la solicitud.");
                }
                if (s.cantidadSolicitada > m.stockActual) {
                    throw new FriendlyException(
                            400,
                            "No hay stock suficiente para entregar la solicitud " + s.folio + " (" + formatearNum(s.cantidadSolicitada)
                                    + " " + m.unidad + " requeridas, " + formatearNum(m.stockActual) + " disponibles).",
                            "Sugerencia: Registre primero una entrada de mercancía o rechace/ajuste la solicitud."
                    );
                }
                double anterior = m.stockActual;
                double nuevo = redondear2(anterior - s.cantidadSolicitada);
                m.stockActual = nuevo;
                m.fechaActualizacion = now;

                registrarMovimientoInterno(actor, m, "SALIDA", s.cantidadSolicitada, anterior, nuevo,
                        "Entrega de solicitud interna a " + s.departamento + " (" + s.solicitanteNombre + ")",
                        s.folio, now);
            }

            s.estado = nuevoEstado;
            s.fechaActualizacion = now;
            s.atendidoPor = actor.nombreCompleto;
            if (!notas.isEmpty()) {
                s.notas = s.notas.isEmpty() ? notas : s.notas + " | Almacén: " + notas;
            }

            guardarSinLock();
            notifyChange("SOLICITUD_ACTUALIZADA");
            return solicitudToMap(s);
        } finally {
            lock.writeLock().unlock();
        }
    }

    public List<Map<String, Object>> listarSolicitudes(String estado) {
        lock.readLock().lock();
        try {
            List<Map<String, Object>> result = new ArrayList<>();
            for (int i = solicitudes.size() - 1; i >= 0; i--) {
                Solicitud s = solicitudes.get(i);
                if (estado != null && !estado.isBlank() && !"TODAS".equalsIgnoreCase(estado)
                        && !s.estado.equalsIgnoreCase(estado)) {
                    continue;
                }
                result.add(solicitudToMap(s));
            }
            return result;
        } finally {
            lock.readLock().unlock();
        }
    }

    // =========================================================================
    // DISCREPANCIAS, REPORTES Y EXPORTACIÓN CSV PARA FINANZAS (RF-07)
    // =========================================================================

    public Map<String, Object> registrarDiscrepancia(Usuario actor, Map<String, Object> body) {
        if (!actor.puedeRegistrarMovimientos() && !"CALIDAD".equals(actor.rol)) {
            throw new FriendlyException(403, "No tiene permisos para registrar conteos físicos o discrepancias.",
                    "Sugerencia: Reporte cualquier anomalía al equipo de Almacén, Calidad o IT.");
        }
        String materialId = JsonUtil.getString(body, "materialId", "").trim();
        double stockFisico = JsonUtil.getDouble(body, "stockFisico", -1);
        String observaciones = JsonUtil.getString(body, "observaciones", "").trim();
        boolean aplicarAjuste = JsonUtil.getBoolean(body, "aplicarAjuste", false);

        if (stockFisico < 0) {
            throw new FriendlyException(400, "El conteo físico no puede ser negativo.",
                    "Sugerencia: Ingrese el número real de unidades contadas físicamente en almacén.");
        }

        lock.writeLock().lock();
        try {
            Material m = materiales.get(materialId);
            if (m == null || !m.activo) {
                throw new FriendlyException(404, "Material no encontrado.",
                        "Sugerencia: Seleccione un material existente en el catálogo.");
            }

            String now = nowStr();
            Discrepancia d = new Discrepancia();
            d.id = nextDiscrepanciaId();
            d.fechaHora = now;
            d.materialId = m.id;
            d.materialCodigo = m.codigo;
            d.materialNombre = m.nombre;
            d.stockSistema = m.stockActual;
            d.stockFisico = redondear2(stockFisico);
            d.diferencia = redondear2(stockFisico - m.stockActual);
            d.reportadoPorId = actor.id;
            d.reportadoPorNombre = actor.nombreCompleto;
            d.observaciones = observaciones.isEmpty() ? "Conteo cíclico de inventario" : observaciones;

            if (aplicarAjuste && Math.abs(d.diferencia) > 0.0001) {
                double anterior = m.stockActual;
                m.stockActual = d.stockFisico;
                m.fechaActualizacion = now;
                registrarMovimientoInterno(actor, m, "AJUSTE_DISCREPANCIA", Math.abs(d.diferencia),
                        anterior, m.stockActual, "Ajuste por discrepancia física (" + d.observaciones + ")",
                        d.id, now);
                d.estado = "RESUELTA";
                d.resolucion = "Stock ajustado automáticamente al conteo físico por " + actor.nombreCompleto;
                d.fechaResolucion = now;
            } else if (Math.abs(d.diferencia) <= 0.0001) {
                d.estado = "RESUELTA";
                d.resolucion = "Sin diferencia detectada en el conteo";
                d.fechaResolucion = now;
            } else {
                d.estado = "ABIERTA";
                d.resolucion = "";
                d.fechaResolucion = "";
            }

            discrepancias.add(d);
            guardarSinLock();
            notifyChange("DISCREPANCIA_REGISTRADA");
            return discrepanciaToMap(d);
        } finally {
            lock.writeLock().unlock();
        }
    }

    public Map<String, Object> resolverDiscrepancia(Usuario actor, String discrepanciaId, Map<String, Object> body) {
        if (!actor.puedeRegistrarMovimientos()) {
            throw new FriendlyException(403, "Solo Almacén o IT pueden resolver y ajustar discrepancias.",
                    "Sugerencia: Contacte al responsable de Almacén para validar el ajuste.");
        }
        boolean aplicarAjuste = JsonUtil.getBoolean(body, "aplicarAjuste", true);
        String resolucion = JsonUtil.getString(body, "resolucion", "Validado tras segundo conteo").trim();

        lock.writeLock().lock();
        try {
            Discrepancia d = discrepancias.stream().filter(x -> x.id.equals(discrepanciaId)).findFirst().orElse(null);
            if (d == null) {
                throw new FriendlyException(404, "Discrepancia no encontrada.",
                        "Sugerencia: Recargue la tabla de discrepancias.");
            }
            if ("RESUELTA".equals(d.estado)) {
                throw new FriendlyException(400, "Esta discrepancia ya fue resuelta.",
                        "Sugerencia: Verifique el historial de discrepancias resueltas.");
            }

            String now = nowStr();
            if (aplicarAjuste) {
                Material m = materiales.get(d.materialId);
                if (m != null && m.activo) {
                    double anterior = m.stockActual;
                    m.stockActual = d.stockFisico;
                    m.fechaActualizacion = now;
                    registrarMovimientoInterno(actor, m, "AJUSTE_DISCREPANCIA",
                            Math.abs(d.stockFisico - anterior), anterior, m.stockActual,
                            "Resolución de discrepancia " + d.id + ": " + resolucion, d.id, now);
                }
            }
            d.estado = "RESUELTA";
            d.resolucion = resolucion + " (por " + actor.nombreCompleto + ")";
            d.fechaResolucion = now;
            guardarSinLock();
            notifyChange("DISCREPANCIA_REGISTRADA");
            return discrepanciaToMap(d);
        } finally {
            lock.writeLock().unlock();
        }
    }

    public List<Map<String, Object>> listarDiscrepancias() {
        lock.readLock().lock();
        try {
            List<Map<String, Object>> out = new ArrayList<>();
            for (int i = discrepancias.size() - 1; i >= 0; i--) {
                out.add(discrepanciaToMap(discrepancias.get(i)));
            }
            return out;
        } finally {
            lock.readLock().unlock();
        }
    }

    public Map<String, Object> obtenerResumenDashboard(int sesionesActivas) {
        lock.readLock().lock();
        try {
            int totalMateriales = 0;
            double totalUnidades = 0;
            double valorTotal = 0;
            int stockBajo = 0;
            int agotados = 0;

            List<Map<String, Object>> alertas = new ArrayList<>();
            for (Material m : materiales.values()) {
                if (!m.activo) {
                    continue;
                }
                totalMateriales++;
                totalUnidades += m.stockActual;
                valorTotal += m.stockActual * m.costoUnitario;
                String est = m.getEstadoStock();
                if ("AGOTADO".equals(est)) {
                    agotados++;
                    alertas.add(materialToMap(m));
                } else if ("BAJO".equals(est)) {
                    stockBajo++;
                    alertas.add(materialToMap(m));
                }
            }

            long solicitudesPendientes = solicitudes.stream()
                    .filter(s -> "PENDIENTE".equals(s.estado) || "APROBADA".equals(s.estado))
                    .count();
            long discrepanciasAbiertas = discrepancias.stream()
                    .filter(d -> "ABIERTA".equals(d.estado))
                    .count();

            List<Map<String, Object>> ultimosMovimientos = new ArrayList<>();
            int limit = Math.max(0, movimientos.size() - 8);
            for (int i = movimientos.size() - 1; i >= limit; i--) {
                ultimosMovimientos.add(movimientoToMap(movimientos.get(i)));
            }

            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("totalMateriales", totalMateriales);
            summary.put("totalUnidades", redondear2(totalUnidades));
            summary.put("valorInventario", redondear2(valorTotal));
            summary.put("stockBajo", stockBajo);
            summary.put("agotados", agotados);
            summary.put("solicitudesPendientes", solicitudesPendientes);
            summary.put("discrepanciasAbiertas", discrepanciasAbiertas);
            summary.put("totalMovimientos", movimientos.size());
            summary.put("usuariosConectados", Math.max(1, sesionesActivas));
            summary.put("alertasStock", alertas);
            summary.put("ultimosMovimientos", ultimosMovimientos);
            return summary;
        } finally {
            lock.readLock().unlock();
        }
    }

    public String exportarCsvStockActual() {
        lock.readLock().lock();
        try {
            StringBuilder sb = new StringBuilder("\uFEFF");
            sb.append("ID,Codigo,Nombre,Categoria,Planta,Ubicacion,Unidad,StockActual,StockMinimo,Estado,CostoUnitarioMXN,ValorTotalMXN,Proveedor,UltimaActualizacion\n");
            for (Material m : materiales.values()) {
                if (!m.activo) {
                    continue;
                }
                double valorTotal = redondear2(m.stockActual * m.costoUnitario);
                sb.append(csvRow(
                        m.id, m.codigo, m.nombre, m.categoria, m.planta, m.ubicacion,
                        m.unidad, formatearNum(m.stockActual), formatearNum(m.stockMinimo),
                        m.getEstadoStock(), String.format(Locale.US, "%.2f", m.costoUnitario),
                        String.format(Locale.US, "%.2f", valorTotal), m.proveedor, m.fechaActualizacion
                )).append('\n');
            }
            return sb.toString();
        } finally {
            lock.readLock().unlock();
        }
    }

    public String exportarCsvHistoricoConsumo(String tipoFiltro) {
        lock.readLock().lock();
        try {
            StringBuilder sb = new StringBuilder("\uFEFF");
            sb.append("ID,FechaHora,Tipo,CodigoMaterial,NombreMaterial,Cantidad,StockAnterior,StockNuevo,OperadorID,OperadorNombre,Departamento,Motivo,Referencia\n");
            for (int i = movimientos.size() - 1; i >= 0; i--) {
                Movimiento mv = movimientos.get(i);
                if (tipoFiltro != null && !tipoFiltro.isBlank() && !"TODOS".equalsIgnoreCase(tipoFiltro)
                        && !mv.tipo.equalsIgnoreCase(tipoFiltro)) {
                    continue;
                }
                sb.append(csvRow(
                        mv.id, mv.fechaHora, mv.tipo, mv.materialCodigo, mv.materialNombre,
                        formatearNum(mv.cantidad), formatearNum(mv.stockAnterior), formatearNum(mv.stockNuevo),
                        mv.operadorId, mv.operadorNombre, mv.departamento, mv.motivo, mv.referencia
                )).append('\n');
            }
            return sb.toString();
        } finally {
            lock.readLock().unlock();
        }
    }

    public String exportarCsvDiscrepancias() {
        lock.readLock().lock();
        try {
            StringBuilder sb = new StringBuilder("\uFEFF");
            sb.append("ID,FechaHora,CodigoMaterial,NombreMaterial,StockSistema,StockFisico,Diferencia,Estado,ReportadoPor,Observaciones,Resolucion,FechaResolucion\n");
            for (int i = discrepancias.size() - 1; i >= 0; i--) {
                Discrepancia d = discrepancias.get(i);
                sb.append(csvRow(
                        d.id, d.fechaHora, d.materialCodigo, d.materialNombre,
                        formatearNum(d.stockSistema), formatearNum(d.stockFisico), formatearNum(d.diferencia),
                        d.estado, d.reportadoPorNombre, d.observaciones, d.resolucion, d.fechaResolucion
                )).append('\n');
            }
            return sb.toString();
        } finally {
            lock.readLock().unlock();
        }
    }

    public String exportarCsvAuditoria(Usuario actor) {
        requerirAdmin(actor);
        lock.readLock().lock();
        try {
            StringBuilder sb = new StringBuilder("\uFEFF");
            sb.append("ID,FechaHora,Usuario,UsuarioID,Rol,TipoEvento,Exitoso,IPOrigen,Detalle\n");
            for (int i = auditorias.size() - 1; i >= 0; i--) {
                AuditoriaAcceso a = auditorias.get(i);
                sb.append(csvRow(
                        a.id, a.fechaHora, a.username, a.usuarioId, a.rol,
                        a.tipoEvento, a.exitoso ? "SI" : "NO", a.ipOrigen, a.detalle
                )).append('\n');
            }
            return sb.toString();
        } finally {
            lock.readLock().unlock();
        }
    }

    // =========================================================================
    // HELPERS Y CONVERSIONES
    // =========================================================================

    private void requerirAdmin(Usuario actor) {
        if (actor == null || !actor.esPrivilegiado()) {
            throw new FriendlyException(
                    403,
                    "Esta función requiere privilegios de Administrador IT.",
                    "Sugerencia: Inicie sesión con una cuenta de rol ADMIN_IT para gestionar usuarios o auditoría."
            );
        }
    }

    private void requerirPermisoCatalogo(Usuario actor) {
        if (actor == null || !actor.puedeModificarCatalogo()) {
            throw new FriendlyException(
                    403,
                    "Su rol (" + (actor == null ? "Invitado" : actor.rol) + ") no permite modificar el catálogo de materiales.",
                    "Sugerencia: Puede consultar el stock en tiempo real o solicitar material desde el módulo de Solicitudes."
            );
        }
    }

    private Usuario copiarUsuario(Usuario u) {
        Usuario c = new Usuario();
        c.id = u.id;
        c.username = u.username;
        c.nombreCompleto = u.nombreCompleto;
        c.rol = u.rol;
        c.departamento = u.departamento;
        c.passwordHash = u.passwordHash;
        c.salt = u.salt;
        c.activo = u.activo;
        c.intentosFallidos = u.intentosFallidos;
        c.bloqueadoHastaEpochMs = u.bloqueadoHastaEpochMs;
        c.ultimoAcceso = u.ultimoAcceso;
        c.fechaCreacion = u.fechaCreacion;
        return c;
    }

    public Map<String, Object> usuarioPublicMap(Usuario u) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", u.id);
        m.put("username", u.username);
        m.put("nombreCompleto", u.nombreCompleto);
        m.put("rol", u.rol);
        m.put("departamento", u.departamento);
        m.put("activo", u.activo);
        m.put("bloqueado", u.bloqueadoHastaEpochMs > System.currentTimeMillis());
        m.put("ultimoAcceso", u.ultimoAcceso);
        m.put("fechaCreacion", u.fechaCreacion);
        m.put("puedeModificarCatalogo", u.puedeModificarCatalogo());
        m.put("puedeRegistrarMovimientos", u.puedeRegistrarMovimientos());
        m.put("puedeAtenderSolicitudes", u.puedeAtenderSolicitudes());
        m.put("puedeCrearSolicitudes", u.puedeCrearSolicitudes());
        m.put("esPrivilegiado", u.esPrivilegiado());
        return m;
    }

    private Map<String, Object> usuarioPersistMap(Usuario u) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", u.id);
        m.put("username", u.username);
        m.put("nombreCompleto", u.nombreCompleto);
        m.put("rol", u.rol);
        m.put("departamento", u.departamento);
        m.put("passwordHash", u.passwordHash);
        m.put("salt", u.salt);
        m.put("activo", u.activo);
        m.put("intentosFallidos", u.intentosFallidos);
        m.put("bloqueadoHastaEpochMs", u.bloqueadoHastaEpochMs);
        m.put("ultimoAcceso", u.ultimoAcceso);
        m.put("fechaCreacion", u.fechaCreacion);
        return m;
    }

    private Map<String, Object> materialToMap(Material mat) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", mat.id);
        m.put("codigo", mat.codigo);
        m.put("nombre", mat.nombre);
        m.put("descripcion", mat.descripcion);
        m.put("categoria", mat.categoria);
        m.put("planta", mat.planta);
        m.put("ubicacion", mat.ubicacion);
        m.put("unidad", mat.unidad);
        m.put("stockActual", mat.stockActual);
        m.put("stockMinimo", mat.stockMinimo);
        m.put("estadoStock", mat.getEstadoStock());
        m.put("costoUnitario", mat.costoUnitario);
        m.put("valorTotal", redondear2(mat.stockActual * mat.costoUnitario));
        m.put("proveedor", mat.proveedor);
        m.put("activo", mat.activo);
        m.put("fechaActualizacion", mat.fechaActualizacion);
        return m;
    }

    private Map<String, Object> movimientoToMap(Movimiento mv) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", mv.id);
        m.put("fechaHora", mv.fechaHora);
        m.put("materialId", mv.materialId);
        m.put("materialCodigo", mv.materialCodigo);
        m.put("materialNombre", mv.materialNombre);
        m.put("tipo", mv.tipo);
        m.put("cantidad", mv.cantidad);
        m.put("stockAnterior", mv.stockAnterior);
        m.put("stockNuevo", mv.stockNuevo);
        m.put("operadorId", mv.operadorId);
        m.put("operadorUsuario", mv.operadorUsuario);
        m.put("operadorNombre", mv.operadorNombre);
        m.put("departamento", mv.departamento);
        m.put("motivo", mv.motivo);
        m.put("referencia", mv.referencia);
        return m;
    }

    private Map<String, Object> solicitudToMap(Solicitud s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", s.id);
        m.put("folio", s.folio);
        m.put("materialId", s.materialId);
        m.put("materialCodigo", s.materialCodigo);
        m.put("materialNombre", s.materialNombre);
        m.put("cantidadSolicitada", s.cantidadSolicitada);
        m.put("unidad", s.unidad);
        m.put("solicitanteId", s.solicitanteId);
        m.put("solicitanteNombre", s.solicitanteNombre);
        m.put("departamento", s.departamento);
        m.put("prioridad", s.prioridad);
        m.put("estado", s.estado);
        m.put("fechaCreacion", s.fechaCreacion);
        m.put("fechaActualizacion", s.fechaActualizacion);
        m.put("notas", s.notas);
        m.put("atendidoPor", s.atendidoPor);
        return m;
    }

    private Map<String, Object> discrepanciaToMap(Discrepancia d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", d.id);
        m.put("fechaHora", d.fechaHora);
        m.put("materialId", d.materialId);
        m.put("materialCodigo", d.materialCodigo);
        m.put("materialNombre", d.materialNombre);
        m.put("stockSistema", d.stockSistema);
        m.put("stockFisico", d.stockFisico);
        m.put("diferencia", d.diferencia);
        m.put("reportadoPorId", d.reportadoPorId);
        m.put("reportadoPorNombre", d.reportadoPorNombre);
        m.put("observaciones", d.observaciones);
        m.put("estado", d.estado);
        m.put("resolucion", d.resolucion);
        m.put("fechaResolucion", d.fechaResolucion);
        return m;
    }

    private Map<String, Object> auditoriaToMap(AuditoriaAcceso a) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", a.id);
        m.put("fechaHora", a.fechaHora);
        m.put("username", a.username);
        m.put("usuarioId", a.usuarioId);
        m.put("rol", a.rol);
        m.put("tipoEvento", a.tipoEvento);
        m.put("exitoso", a.exitoso);
        m.put("detalle", a.detalle);
        m.put("ipOrigen", a.ipOrigen);
        return m;
    }

    private static double redondear2(double val) {
        return Math.round(val * 100.0) / 100.0;
    }

    private static String formatearNum(double val) {
        if (Math.abs(val - Math.rint(val)) < 0.0001) {
            return String.valueOf((long) Math.rint(val));
        }
        return String.format(Locale.US, "%.2f", val);
    }

    private static String csvRow(String... cols) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cols.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            String v = cols[i] == null ? "" : cols[i];
            boolean needsQuotes = v.contains(",") || v.contains("\"") || v.contains("\n") || v.contains("\r");
            if (needsQuotes) {
                sb.append('"').append(v.replace("\"", "\"\"")).append('"');
            } else {
                sb.append(v);
            }
        }
        return sb.toString();
    }
}
