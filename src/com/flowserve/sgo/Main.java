package com.flowserve.sgo;

import com.flowserve.sgo.security.SessionManager;
import com.flowserve.sgo.storage.InventoryDatabase;
import com.flowserve.sgo.web.SgoHttpServer;

import java.awt.Desktop;
import java.net.URI;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Punto de entrada principal del Sistema de Gestión Operativo (SGO) de Inventario - FlowServe.
 */
public class Main {
    public static void main(String[] args) throws Exception {
        int port = 8080;
        if (args.length > 0) {
            port = Integer.parseInt(args[0]);
        } else if (System.getenv("SGO_PORT") != null) {
            port = Integer.parseInt(System.getenv("SGO_PORT"));
        }

        Path baseDir = Paths.get("").toAbsolutePath();
        Path dbFile = baseDir.resolve("data").resolve("flowserve_db.json");
        Path webRoot = baseDir.resolve("resources").resolve("web");

        InventoryDatabase db = new InventoryDatabase(dbFile);
        SessionManager sessionManager = new SessionManager();
        SgoHttpServer server = new SgoHttpServer(port, db, sessionManager, webRoot);
        server.start();

        String url = "http://localhost:" + server.getPort();
        System.out.println("============================================================");
        System.out.println("  FlowServe SGO - Sistema de Gestión de Inventario (24/7)");
        System.out.println("  URL local: " + url);
        System.out.println("  Base de datos: " + dbFile);
        System.out.println("  Presiona Ctrl+C para detener el servidor.");
        System.out.println("============================================================");

        boolean noBrowser = Boolean.parseBoolean(System.getProperty("sgo.noBrowser", "false"));
        if (!noBrowser && Desktop.isDesktopSupported()) {
            try {
                Desktop.getDesktop().browse(new URI(url));
            } catch (Exception ignored) {
            }
        }

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.out.println("Deteniendo servidor FlowServe SGO...");
            server.stop();
        }));
    }
}
