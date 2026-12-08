package com.flowserve.sgo.web;

import com.flowserve.sgo.model.Usuario;
import com.flowserve.sgo.security.SessionManager;
import com.flowserve.sgo.storage.InventoryDatabase;
import com.flowserve.sgo.storage.JsonUtil;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Servidor HTTP concurrente del SGO FlowServe.
 * Atiende API REST, exportación CSV, archivos estáticos y eventos en tiempo real (SSE)
 * utilizando Virtual Threads de Java para soportar >= 20 usuarios simultáneos (RNF-05).
 */
public class SgoHttpServer {
    private final HttpServer server;
    private final ExecutorService executor;
    private final InventoryDatabase db;
    private final SessionManager sessionManager;
    private final Path webRoot;
    private final List<OutputStream> sseClients = new CopyOnWriteArrayList<>();

    public SgoHttpServer(int port, InventoryDatabase db, SessionManager sessionManager, Path webRoot) throws IOException {
        this.db = db;
        this.sessionManager = sessionManager;
        this.webRoot = webRoot;
        this.server = HttpServer.create(new InetSocketAddress(port), 128);
        this.executor = Executors.newVirtualThreadPerTaskExecutor();
        this.server.setExecutor(this.executor);

        this.db.addChangeListener(this::broadcastEvent);

        server.createContext("/api/", this::handleApi);
        server.createContext("/", this::handleStatic);
    }

    public void start() {
        server.start();
    }

    public void stop() {
        server.stop(1);
        executor.shutdownNow();
    }

    public int getPort() {
        return server.getAddress().getPort();
    }

    private void broadcastEvent(String eventName) {
        if (sseClients.isEmpty()) {
            return;
        }
        byte[] payload = ("event: update\ndata: " + eventName + "\n\n").getBytes(StandardCharsets.UTF_8);
        for (OutputStream os : sseClients) {
            try {
                synchronized (os) {
                    os.write(payload);
                    os.flush();
                }
            } catch (IOException e) {
                sseClients.remove(os);
            }
        }
    }

    private void handleApi(HttpExchange exchange) throws IOException {
        addCorsHeaders(exchange.getResponseHeaders());
        if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
            return;
        }

        String path = exchange.getRequestURI().getPath();
        String method = exchange.getRequestMethod().toUpperCase(Locale.ROOT);
        Map<String, String> queryParams = parseQuery(exchange.getRequestURI().getRawQuery());

        try {
            if ("/api/health".equals(path) && "GET".equals(method)) {
                sendJson(exchange, 200, Map.of(
                        "status", "OK",
                        "sistema", "FlowServe SGO Inventario",
                        "usuariosConectados", sessionManager.contarSesionesActivas()
                ));
                return;
            }

            if ("/api/auth/login".equals(path) && "POST".equals(method)) {
                Map<String, Object> body = readJsonBody(exchange);
                String username = JsonUtil.getString(body, "username", "");
                String password = JsonUtil.getString(body, "password", "");
                String ip = extractClientIp(exchange);
                Usuario u = db.autenticar(username, password, ip);
                String token = sessionManager.crearSesion(u.id, u.username, ip);
                Map<String, Object> resp = new LinkedHashMap<>();
                resp.put("token", token);
                resp.put("usuario", db.usuarioPublicMap(u));
                sendJson(exchange, 200, resp);
                return;
            }

            // Rutas protegidas por sesión
            Usuario actor = requireAuth(exchange, queryParams);

            if ("/api/auth/me".equals(path) && "GET".equals(method)) {
                sendJson(exchange, 200, Map.of("usuario", db.usuarioPublicMap(actor)));
                return;
            }

            if ("/api/auth/logout".equals(path) && "POST".equals(method)) {
                String token = extractToken(exchange, queryParams);
                sessionManager.cerrarSesion(token);
                db.registrarLogout(actor, extractClientIp(exchange));
                sendJson(exchange, 200, Map.of("ok", true));
                return;
            }

            if ("/api/events".equals(path) && "GET".equals(method)) {
                handleSse(exchange);
                return;
            }

            if ("/api/dashboard".equals(path) && "GET".equals(method)) {
                sendJson(exchange, 200, db.obtenerResumenDashboard(sessionManager.contarSesionesActivas()));
                return;
            }

            // Materiales (RF-01, RF-06, RF-08)
            if ("/api/materiales".equals(path)) {
                if ("GET".equals(method)) {
                    List<Map<String, Object>> lista = db.listarMateriales(
                            queryParams.get("q"),
                            queryParams.get("categoria"),
                            queryParams.get("planta"),
                            queryParams.get("estado")
                    );
                    sendJson(exchange, 200, Map.of("items", lista));
                    return;
                }
                if ("POST".equals(method)) {
                    Map<String, Object> creado = db.crearMaterial(actor, readJsonBody(exchange));
                    sendJson(exchange, 201, creado);
                    return;
                }
            }

            if (path.startsWith("/api/materiales/")) {
                String id = path.substring("/api/materiales/".length());
                if ("PUT".equals(method)) {
                    sendJson(exchange, 200, db.actualizarMaterial(actor, id, readJsonBody(exchange)));
                    return;
                }
                if ("DELETE".equals(method)) {
                    db.eliminarMaterial(actor, id);
                    sendJson(exchange, 200, Map.of("ok", true));
                    return;
                }
            }

            // Movimientos (RF-02, RF-03)
            if ("/api/movimientos".equals(path)) {
                if ("GET".equals(method)) {
                    List<Map<String, Object>> movs = db.listarMovimientos(
                            queryParams.get("materialId"),
                            queryParams.get("tipo"),
                            queryParams.get("q")
                    );
                    sendJson(exchange, 200, Map.of("items", movs));
                    return;
                }
                if ("POST".equals(method)) {
                    sendJson(exchange, 201, db.registrarMovimiento(actor, readJsonBody(exchange)));
                    return;
                }
            }

            // Solicitudes de Manufactura (RF-05)
            if ("/api/solicitudes".equals(path)) {
                if ("GET".equals(method)) {
                    sendJson(exchange, 200, Map.of("items", db.listarSolicitudes(queryParams.get("estado"))));
                    return;
                }
                if ("POST".equals(method)) {
                    sendJson(exchange, 201, db.crearSolicitud(actor, readJsonBody(exchange)));
                    return;
                }
            }

            if (path.startsWith("/api/solicitudes/") && path.endsWith("/estado") && "PUT".equals(method)) {
                String id = path.substring("/api/solicitudes/".length(), path.length() - "/estado".length());
                sendJson(exchange, 200, db.actualizarEstadoSolicitud(actor, id, readJsonBody(exchange)));
                return;
            }

            // Discrepancias (RF-07)
            if ("/api/discrepancias".equals(path)) {
                if ("GET".equals(method)) {
                    sendJson(exchange, 200, Map.of("items", db.listarDiscrepancias()));
                    return;
                }
                if ("POST".equals(method)) {
                    sendJson(exchange, 201, db.registrarDiscrepancia(actor, readJsonBody(exchange)));
                    return;
                }
            }

            if (path.startsWith("/api/discrepancias/") && path.endsWith("/resolver") && "PUT".equals(method)) {
                String id = path.substring("/api/discrepancias/".length(), path.length() - "/resolver".length());
                sendJson(exchange, 200, db.resolverDiscrepancia(actor, id, readJsonBody(exchange)));
                return;
            }

            // Exportación CSV para Finanzas y Reportes (RF-07)
            if ("/api/reportes/csv/stock".equals(path) && "GET".equals(method)) {
                sendCsv(exchange, "flowserve_stock_actual.csv", db.exportarCsvStockActual());
                return;
            }
            if ("/api/reportes/csv/consumo".equals(path) && "GET".equals(method)) {
                sendCsv(exchange, "flowserve_historico_consumo.csv", db.exportarCsvHistoricoConsumo(queryParams.get("tipo")));
                return;
            }
            if ("/api/reportes/csv/discrepancias".equals(path) && "GET".equals(method)) {
                sendCsv(exchange, "flowserve_discrepancias.csv", db.exportarCsvDiscrepancias());
                return;
            }
            if ("/api/reportes/csv/auditoria".equals(path) && "GET".equals(method)) {
                sendCsv(exchange, "flowserve_auditoria_acceso.csv", db.exportarCsvAuditoria(actor));
                return;
            }

            // Usuarios y Auditoría (RNF-06, RNF-07)
            if ("/api/usuarios".equals(path)) {
                if ("GET".equals(method)) {
                    sendJson(exchange, 200, Map.of("items", db.listarUsuarios(actor)));
                    return;
                }
                if ("POST".equals(method)) {
                    sendJson(exchange, 201, db.crearUsuario(actor, readJsonBody(exchange), extractClientIp(exchange)));
                    return;
                }
            }

            if (path.startsWith("/api/usuarios/") && path.endsWith("/estado") && "PUT".equals(method)) {
                String id = path.substring("/api/usuarios/".length(), path.length() - "/estado".length());
                boolean activo = JsonUtil.getBoolean(readJsonBody(exchange), "activo", true);
                sendJson(exchange, 200, db.cambiarEstadoUsuario(actor, id, activo, extractClientIp(exchange)));
                return;
            }

            if (path.startsWith("/api/usuarios/") && path.endsWith("/password") && "PUT".equals(method)) {
                String id = path.substring("/api/usuarios/".length(), path.length() - "/password".length());
                String nuevaPassword = JsonUtil.getString(readJsonBody(exchange), "password", "");
                db.cambiarPassword(actor, id, nuevaPassword, extractClientIp(exchange));
                sendJson(exchange, 200, Map.of("ok", true));
                return;
            }

            if ("/api/auditoria".equals(path) && "GET".equals(method)) {
                sendJson(exchange, 200, Map.of("items", db.listarAuditorias(actor, queryParams.get("tipo"))));
                return;
            }

            sendJson(exchange, 404, Map.of(
                    "error", "Ruta de API no encontrada: " + path,
                    "sugerencia", "Verifique la operación solicitada o recargue la página."
            ));
        } catch (FriendlyException fe) {
            sendJson(exchange, fe.getStatusCode(), Map.of(
                    "error", fe.getMessage(),
                    "sugerencia", fe.getSugerencia()
            ));
        } catch (IllegalArgumentException iae) {
            sendJson(exchange, 400, Map.of(
                    "error", "Los datos enviados no tienen el formato esperado.",
                    "sugerencia", "Revise los campos capturados e intente nuevamente."
            ));
        } catch (Exception ex) {
            sendJson(exchange, 500, Map.of(
                    "error", "Ocurrió un problema inesperado al procesar la operación.",
                    "sugerencia", "Intente nuevamente en unos segundos; si persiste, contacte al departamento de IT."
            ));
        }
    }

    private void handleSse(HttpExchange exchange) throws IOException {
        Headers h = exchange.getResponseHeaders();
        h.set("Content-Type", "text/event-stream; charset=utf-8");
        h.set("Cache-Control", "no-cache");
        h.set("Connection", "keep-alive");
        exchange.sendResponseHeaders(200, 0);

        OutputStream os = exchange.getResponseBody();
        sseClients.add(os);
        try {
            synchronized (os) {
                os.write("event: connected\ndata: ok\n\n".getBytes(StandardCharsets.UTF_8));
                os.flush();
            }
            // Mantener conexión abierta con heartbeat cada 25 segundos
            while (sseClients.contains(os)) {
                Thread.sleep(25000);
                synchronized (os) {
                    os.write(": ping\n\n".getBytes(StandardCharsets.UTF_8));
                    os.flush();
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException ignored) {
        } finally {
            sseClients.remove(os);
            try {
                os.close();
            } catch (IOException ignored) {
            }
        }
    }

    private void handleStatic(HttpExchange exchange) throws IOException {
        String rawPath = exchange.getRequestURI().getPath();
        if ("/".equals(rawPath)) {
            rawPath = "/index.html";
        }

        String cleanPath = rawPath.replace("..", "");
        if (cleanPath.startsWith("/")) {
            cleanPath = cleanPath.substring(1);
        }

        byte[] content = null;
        Path diskFile = webRoot.resolve(cleanPath).normalize();
        if (diskFile.startsWith(webRoot) && Files.isRegularFile(diskFile)) {
            content = Files.readAllBytes(diskFile);
        } else {
            try (InputStream is = getClass().getResourceAsStream("/web/" + cleanPath)) {
                if (is != null) {
                    content = is.readAllBytes();
                }
            }
        }

        if (content == null) {
            byte[] notFound = "Recurso no encontrado".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
            exchange.sendResponseHeaders(404, notFound.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(notFound);
            }
            return;
        }

        exchange.getResponseHeaders().set("Content-Type", guessContentType(cleanPath));
        exchange.getResponseHeaders().set("Cache-Control", "no-cache");
        exchange.sendResponseHeaders(200, content.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(content);
        }
    }

    private Usuario requireAuth(HttpExchange exchange, Map<String, String> queryParams) {
        String token = extractToken(exchange, queryParams);
        SessionManager.SessionInfo session = sessionManager.validarSesion(token);
        if (session == null) {
            throw new FriendlyException(
                    401,
                    "Su sesión ha expirado o no ha iniciado sesión.",
                    "Sugerencia: Ingrese nuevamente con su usuario y contraseña para continuar trabajando."
            );
        }
        Usuario u = db.obtenerUsuarioPorId(session.usuarioId);
        if (u == null || !u.activo) {
            sessionManager.cerrarSesion(token);
            throw new FriendlyException(
                    401,
                    "El usuario de esta sesión ya no está activo.",
                    "Sugerencia: Contacte al departamento de IT para verificar su cuenta."
            );
        }
        return u;
    }

    private String extractToken(HttpExchange exchange, Map<String, String> queryParams) {
        String auth = exchange.getRequestHeaders().getFirst("Authorization");
        if (auth != null && auth.startsWith("Bearer ")) {
            return auth.substring(7).trim();
        }
        return queryParams.getOrDefault("token", "");
    }

    private String extractClientIp(HttpExchange exchange) {
        String forwarded = exchange.getRequestHeaders().getFirst("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return exchange.getRemoteAddress() != null && exchange.getRemoteAddress().getAddress() != null
                ? exchange.getRemoteAddress().getAddress().getHostAddress()
                : "local";
    }

    private Map<String, Object> readJsonBody(HttpExchange exchange) throws IOException {
        String raw = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        return JsonUtil.parseObject(raw);
    }

    private void sendJson(HttpExchange exchange, int status, Object data) throws IOException {
        byte[] bytes = JsonUtil.stringify(data).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private void sendCsv(HttpExchange exchange, String fileName, String csvContent) throws IOException {
        byte[] bytes = csvContent.getBytes(StandardCharsets.UTF_8);
        Headers h = exchange.getResponseHeaders();
        h.set("Content-Type", "text/csv; charset=utf-8");
        h.set("Content-Disposition", "attachment; filename=\"" + fileName + "\"");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private void addCorsHeaders(Headers headers) {
        headers.set("Access-Control-Allow-Origin", "*");
        headers.set("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS");
        headers.set("Access-Control-Allow-Headers", "Content-Type, Authorization");
    }

    private Map<String, String> parseQuery(String rawQuery) {
        Map<String, String> map = new HashMap<>();
        if (rawQuery == null || rawQuery.isBlank()) {
            return map;
        }
        for (String pair : rawQuery.split("&")) {
            int idx = pair.indexOf('=');
            if (idx > 0) {
                String k = URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8);
                String v = URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8);
                map.put(k, v);
            }
        }
        return map;
    }

    private String guessContentType(String path) {
        if (path.endsWith(".html")) return "text/html; charset=utf-8";
        if (path.endsWith(".css")) return "text/css; charset=utf-8";
        if (path.endsWith(".js")) return "application/javascript; charset=utf-8";
        if (path.endsWith(".svg")) return "image/svg+xml";
        if (path.endsWith(".png")) return "image/png";
        return "application/octet-stream";
    }
}
