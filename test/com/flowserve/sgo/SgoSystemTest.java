package com.flowserve.sgo;

import com.flowserve.sgo.model.Usuario;
import com.flowserve.sgo.security.SessionManager;
import com.flowserve.sgo.storage.InventoryDatabase;
import com.flowserve.sgo.storage.JsonUtil;
import com.flowserve.sgo.web.FriendlyException;
import com.flowserve.sgo.web.SgoHttpServer;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;

/**
 * Suite de pruebas automatizadas del SGO FlowServe (ejecutar con: java -ea ...).
 */
public class SgoSystemTest {

    public static void main(String[] args) throws Exception {
        Path tmpDir = Files.createTempDirectory("flowserve-sgo-test");
        Path dbFile = tmpDir.resolve("test_db.json");
        Path webRoot = Path.of("resources", "web").toAbsolutePath();

        InventoryDatabase db = new InventoryDatabase(dbFile);
        SessionManager sessions = new SessionManager();

        testSeguridadYAuditoria(db);
        testCrudYBusquedaRapida(db);
        testMovimientosYTrazabilidad(db);
        testSolicitudesManufactura(db);
        testDiscrepanciasYReportesCsv(db);
        testConcurrencia25UsuariosHttp(db, sessions, webRoot);

        System.out.println("TODAS LAS PRUEBAS PASARON EXITOSAMENTE.");
    }

    private static void testSeguridadYAuditoria(InventoryDatabase db) {
        Usuario admin = db.autenticar("admin.it", "Admin@2026", "127.0.0.1");
        assert "ADMIN_IT".equals(admin.rol);

        // Contraseña débil rechazada con sugerencia en español (RNF-06, RNF-03)
        boolean rechazoDebil = false;
        try {
            db.crearUsuario(admin, Map.of(
                    "username", "op.prueba",
                    "nombreCompleto", "Operador Prueba",
                    "rol", "OPERADOR_ALMACEN",
                    "password", "12345"
            ), "127.0.0.1");
        } catch (FriendlyException fe) {
            rechazoDebil = fe.getMessage().contains("corta") && fe.getSugerencia().contains("Sugerencia");
        }
        assert rechazoDebil : "Debe rechazar contraseña débil con mensaje amigable";

        // Crear usuario válido
        Map<String, Object> nuevo = db.crearUsuario(admin, Map.of(
                "username", "op.prueba",
                "nombreCompleto", "Operador Prueba",
                "rol", "OPERADOR_ALMACEN",
                "password", "Prueba#2026"
        ), "127.0.0.1");
        assert "op.prueba".equals(nuevo.get("username"));

        // 5 intentos fallidos bloquean la cuenta y generan auditoría (RNF-07)
        for (int i = 0; i < 5; i++) {
            try {
                db.autenticar("op.prueba", "ClaveIncorrecta!", "10.0.0.15");
                assert false : "No debe autenticar contraseña incorrecta";
            } catch (FriendlyException expected) {
                assert expected.getStatusCode() == 401;
            }
        }

        boolean bloqueada = false;
        try {
            db.autenticar("op.prueba", "Prueba#2026", "10.0.0.15");
        } catch (FriendlyException fe) {
            bloqueada = fe.getStatusCode() == 423;
        }
        assert bloqueada : "Cuenta debe estar bloqueada tras 5 intentos fallidos";

        List<Map<String, Object>> bloqueos = db.listarAuditorias(admin, "BLOQUEO_CUENTA");
        assert !bloqueos.isEmpty() : "Debe existir registro de auditoría de bloqueo";
        System.out.println("[OK] Seguridad, política de contraseñas y auditoría de accesos (RNF-06, RNF-07)");
    }

    private static void testCrudYBusquedaRapida(InventoryDatabase db) {
        Usuario almacen = db.autenticar("almacen.norte", "Almacen@2026", "127.0.0.1");

        long t0 = System.nanoTime();
        List<Map<String, Object>> buscados = db.listarMateriales("Sello", "TODAS", "TODAS", "TODOS");
        long elapsedMs = (System.nanoTime() - t0) / 1_000_000;
        assert !buscados.isEmpty();
        assert elapsedMs < 3000 : "La búsqueda superó 3 segundos (RNF-04)";

        Map<String, Object> creado = db.crearMaterial(almacen, Map.of(
                "codigo", "FS-TEST-999",
                "nombre", "Brida Acero Inox 4\"",
                "categoria", "Bridas",
                "planta", "Planta Norte 1",
                "ubicacion", "Pasillo Z-09",
                "unidad", "pz",
                "stockActual", 15,
                "stockMinimo", 5,
                "costoUnitario", 1200.0
        ));
        String id = String.valueOf(creado.get("id"));
        db.actualizarMaterial(almacen, id, Map.of("nombre", "Brida Acero Inox 4\" ANSI"));
        assert !db.listarMateriales("FS-TEST-999", null, null, null).isEmpty();

        db.eliminarMaterial(almacen, id);
        assert db.listarMateriales("FS-TEST-999", null, null, null).isEmpty();
        System.out.println("[OK] CRUD de materiales y búsqueda instantánea <3s (RF-01, RF-08, RNF-04)");
    }

    private static void testMovimientosYTrazabilidad(InventoryDatabase db) {
        Usuario almacen = db.autenticar("almacen.norte", "Almacen@2026", "127.0.0.1");
        List<Map<String, Object>> mats = db.listarMateriales("FS-SM-001", null, null, null);
        String matId = String.valueOf(mats.get(0).get("id"));
        double stockIni = ((Number) mats.get(0).get("stockActual")).doubleValue();

        Map<String, Object> entrada = db.registrarMovimiento(almacen, Map.of(
                "materialId", matId,
                "tipo", "ENTRADA",
                "cantidad", 5,
                "motivo", "Compra de reposición",
                "referencia", "OC-9901"
        ));
        assert ((Number) entrada.get("stockNuevo")).doubleValue() == stockIni + 5;
        assert almacen.id.equals(entrada.get("operadorId"));

        // Rechazar salida mayor al stock disponible con sugerencia en español
        boolean rechazoSalida = false;
        try {
            db.registrarMovimiento(almacen, Map.of(
                    "materialId", matId,
                    "tipo", "SALIDA",
                    "cantidad", 99999,
                    "motivo", "Prueba exceso"
            ));
        } catch (FriendlyException fe) {
            rechazoSalida = fe.getMessage().contains("Stock insuficiente") && fe.getSugerencia().contains("Sugerencia");
        }
        assert rechazoSalida : "Debe rechazar salidas mayores al stock disponible";
        System.out.println("[OK] Movimientos en tiempo real y trazabilidad completa (RF-02, RF-03, RNF-03)");
    }

    private static void testSolicitudesManufactura(InventoryDatabase db) {
        Usuario mfg = db.autenticar("mfg.linea1", "Manuf@2026", "127.0.0.1");
        Usuario almacen = db.autenticar("almacen.norte", "Almacen@2026", "127.0.0.1");

        List<Map<String, Object>> mats = db.listarMateriales("FS-VAL-301", null, null, null);
        String matId = String.valueOf(mats.get(0).get("id"));
        double stockAntes = ((Number) mats.get(0).get("stockActual")).doubleValue();

        Map<String, Object> sol = db.crearSolicitud(mfg, Map.of(
                "materialId", matId,
                "cantidadSolicitada", 3,
                "prioridad", "ALTA",
                "notas", "Línea ensamble bombas"
        ));
        String solId = String.valueOf(sol.get("id"));
        db.actualizarEstadoSolicitud(almacen, solId, Map.of("estado", "APROBADA"));
        Map<String, Object> entregada = db.actualizarEstadoSolicitud(almacen, solId, Map.of("estado", "ENTREGADA"));
        assert "ENTREGADA".equals(entregada.get("estado"));

        double stockDespues = ((Number) db.listarMateriales("FS-VAL-301", null, null, null).get(0).get("stockActual")).doubleValue();
        assert Math.abs(stockDespues - (stockAntes - 3)) < 0.001 : "La entrega debe descontar stock automáticamente";
        System.out.println("[OK] Módulo de solicitudes de Manufactura (RF-05)");
    }

    private static void testDiscrepanciasYReportesCsv(InventoryDatabase db) {
        Usuario almacen = db.autenticar("almacen.norte", "Almacen@2026", "127.0.0.1");
        List<Map<String, Object>> mats = db.listarMateriales("FS-EMP-042", null, null, null);
        String matId = String.valueOf(mats.get(0).get("id"));

        Map<String, Object> disc = db.registrarDiscrepancia(almacen, Map.of(
                "materialId", matId,
                "stockFisico", 60,
                "observaciones", "Conteo anual",
                "aplicarAjuste", true
        ));
        assert "RESUELTA".equals(disc.get("estado"));

        String csvStock = db.exportarCsvStockActual();
        String csvConsumo = db.exportarCsvHistoricoConsumo("TODOS");
        String csvDisc = db.exportarCsvDiscrepancias();
        assert csvStock.contains("ValorTotalMXN") && csvStock.contains("FS-EMP-042");
        assert csvConsumo.contains("OperadorID");
        assert csvDisc.contains("StockFisico");
        System.out.println("[OK] Discrepancias y exportación .CSV para Finanzas (RF-07)");
    }

    private static void testConcurrencia25UsuariosHttp(InventoryDatabase db, SessionManager sessions, Path webRoot) throws Exception {
        SgoHttpServer server = new SgoHttpServer(0, db, sessions, webRoot);
        server.start();
        try {
            int port = server.getPort();
            HttpClient client = HttpClient.newHttpClient();

            // Login como Almacén para obtener token
            HttpRequest loginReq = HttpRequest.newBuilder()
                    .uri(URI.create("http://localhost:" + port + "/api/auth/login"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString("{\"username\":\"almacen.norte\",\"password\":\"Almacen@2026\"}"))
                    .build();
            HttpResponse<String> loginRes = client.send(loginReq, HttpResponse.BodyHandlers.ofString());
            assert loginRes.statusCode() == 200;
            String token = JsonUtil.getString(JsonUtil.parseObject(loginRes.body()), "token", "");

            // Crear material de prueba con stock inicial 100
            HttpRequest createReq = HttpRequest.newBuilder()
                    .uri(URI.create("http://localhost:" + port + "/api/materiales"))
                    .header("Authorization", "Bearer " + token)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(
                            "{\"codigo\":\"FS-CONC-25\",\"nombre\":\"Componente Concurrencia\",\"categoria\":\"Test\",\"planta\":\"Planta Norte 1\",\"unidad\":\"pz\",\"stockActual\":100,\"stockMinimo\":5,\"costoUnitario\":10}"
                    )).build();
            HttpResponse<String> createRes = client.send(createReq, HttpResponse.BodyHandlers.ofString());
            assert createRes.statusCode() == 201;
            String matId = JsonUtil.getString(JsonUtil.parseObject(createRes.body()), "id", "");

            // 25 hilos simultáneos: cada uno consulta stock y retira 2 unidades (total = 50 retiradas)
            int numUsuarios = 25;
            ExecutorService pool = Executors.newFixedThreadPool(numUsuarios);
            CountDownLatch startGate = new CountDownLatch(1);
            List<Future<Integer>> futures = new ArrayList<>();

            for (int i = 0; i < numUsuarios; i++) {
                final int idx = i;
                futures.add(pool.submit(() -> {
                    startGate.await();
                    HttpRequest getReq = HttpRequest.newBuilder()
                            .uri(URI.create("http://localhost:" + port + "/api/materiales?q=FS-CONC-25"))
                            .header("Authorization", "Bearer " + token)
                            .GET().build();
                    HttpResponse<String> getRes = client.send(getReq, HttpResponse.BodyHandlers.ofString());
                    if (getRes.statusCode() != 200) return getRes.statusCode();

                    HttpRequest movReq = HttpRequest.newBuilder()
                            .uri(URI.create("http://localhost:" + port + "/api/movimientos"))
                            .header("Authorization", "Bearer " + token)
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(
                                    "{\"materialId\":\"" + matId + "\",\"tipo\":\"SALIDA\",\"cantidad\":2,\"motivo\":\"Prueba concurrente #" + idx + "\"}"
                            )).build();
                    HttpResponse<String> movRes = client.send(movReq, HttpResponse.BodyHandlers.ofString());
                    return movRes.statusCode();
                }));
            }

            startGate.countDown();
            for (Future<Integer> f : futures) {
                int code = f.get(10, TimeUnit.SECONDS);
                assert code == 201 : "Error en petición concurrente, código: " + code;
            }
            pool.shutdown();

            double stockFinal = ((Number) db.listarMateriales("FS-CONC-25", null, null, null).get(0).get("stockActual")).doubleValue();
            assert Math.abs(stockFinal - 50.0) < 0.001 : "Stock final esperado 50, obtenido " + stockFinal;
            System.out.println("[OK] Concurrencia HTTP con 25 usuarios simultáneos sin pérdida de datos (RNF-05)");
        } finally {
            server.stop();
        }
    }
}
