package com.flowserve.sgo;

import com.flowserve.sgo.model.Usuario;
import com.flowserve.sgo.storage.InventoryDatabase;
import com.flowserve.sgo.web.FriendlyException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pruebas unitarias y de integración con JUnit 5 para ejecución en CI (Travis-CI / Drone / GitHub Actions).
 */
class SgoJUnitTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("RF-01 & RF-08: Crear material y realizar búsqueda instantánea (<3s)")
    void testCrudYBusquedaRapida() {
        InventoryDatabase db = new InventoryDatabase(tempDir.resolve("db.json"));
        Usuario almacen = db.autenticar("almacen.norte", "Almacen@2026", "127.0.0.1");

        Map<String, Object> creado = db.crearMaterial(almacen, Map.of(
                "codigo", "FS-JUNIT-01",
                "nombre", "Válvula Compuerta 6\"",
                "categoria", "Válvulas",
                "planta", "Planta Norte 1",
                "ubicacion", "Pasillo A-10",
                "unidad", "pz",
                "stockActual", 12,
                "stockMinimo", 4,
                "costoUnitario", 3500.0
        ));
        assertNotNull(creado.get("id"));

        long t0 = System.nanoTime();
        List<Map<String, Object>> resultado = db.listarMateriales("FS-JUNIT-01", "TODAS", "TODAS", "TODOS");
        long elapsedMs = (System.nanoTime() - t0) / 1_000_000;

        assertEquals(1, resultado.size());
        assertTrue(elapsedMs < 3000, "La búsqueda debe responder en menos de 3 segundos (RNF-04)");
    }

    @Test
    @DisplayName("RF-02, RF-03 & RNF-03: Movimiento de salida con validación de stock y sugerencia en español")
    void testMovimientoYTrazabilidad() {
        InventoryDatabase db = new InventoryDatabase(tempDir.resolve("db.json"));
        Usuario almacen = db.autenticar("almacen.norte", "Almacen@2026", "127.0.0.1");
        String matId = String.valueOf(db.listarMateriales("FS-SM-001", null, null, null).get(0).get("id"));

        Map<String, Object> mov = db.registrarMovimiento(almacen, Map.of(
                "materialId", matId,
                "tipo", "ENTRADA",
                "cantidad", 5,
                "motivo", "Reposición JUnit",
                "referencia", "OC-JUNIT"
        ));
        assertEquals(almacen.id, mov.get("operadorId"));

        FriendlyException ex = assertThrows(FriendlyException.class, () ->
                db.registrarMovimiento(almacen, Map.of(
                        "materialId", matId,
                        "tipo", "SALIDA",
                        "cantidad", 99999,
                        "motivo", "Exceso de prueba"
                ))
        );
        assertTrue(ex.getMessage().contains("Stock insuficiente"));
        assertTrue(ex.getSugerencia().contains("Sugerencia"));
    }

    @Test
    @DisplayName("RF-05 & RF-07: Entrega de solicitud descuenta stock y genera CSV para Finanzas")
    void testSolicitudYExportacionCsv() {
        InventoryDatabase db = new InventoryDatabase(tempDir.resolve("db.json"));
        Usuario mfg = db.autenticar("mfg.linea1", "Manuf@2026", "127.0.0.1");
        Usuario almacen = db.autenticar("almacen.norte", "Almacen@2026", "127.0.0.1");

        Map<String, Object> mat = db.listarMateriales("FS-VAL-301", null, null, null).get(0);
        String matId = String.valueOf(mat.get("id"));
        double stockInicial = ((Number) mat.get("stockActual")).doubleValue();

        Map<String, Object> sol = db.crearSolicitud(mfg, Map.of(
                "materialId", matId,
                "cantidadSolicitada", 2,
                "prioridad", "ALTA",
                "notas", "Prueba JUnit Manufactura"
        ));
        db.actualizarEstadoSolicitud(almacen, String.valueOf(sol.get("id")), Map.of("estado", "ENTREGADA"));

        double stockFinal = ((Number) db.listarMateriales("FS-VAL-301", null, null, null).get(0).get("stockActual")).doubleValue();
        assertEquals(stockInicial - 2, stockFinal, 0.001);

        String csv = db.exportarCsvStockActual();
        assertTrue(csv.contains("ValorTotalMXN"));
        assertTrue(csv.contains("FS-VAL-301"));
    }

    @Test
    @DisplayName("RNF-06 & RNF-07: Política de contraseñas y auditoría de intentos fallidos")
    void testSeguridadYAuditoria() {
        InventoryDatabase db = new InventoryDatabase(tempDir.resolve("db.json"));
        Usuario admin = db.autenticar("admin.it", "Admin@2026", "127.0.0.1");

        assertThrows(FriendlyException.class, () ->
                db.crearUsuario(admin, Map.of(
                        "username", "test.debil",
                        "nombreCompleto", "Usuario Prueba",
                        "rol", "MANUFACTURA",
                        "password", "123"
                ), "127.0.0.1")
        );

        assertThrows(FriendlyException.class, () ->
                db.autenticar("almacen.norte", "Incorrecta!", "10.0.0.5")
        );
        assertFalse(db.listarAuditorias(admin, "LOGIN_FALLIDO").isEmpty());
    }
}
