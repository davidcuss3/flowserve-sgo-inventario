package com.flowserve.sgo.web;

/**
 * Excepción controlada con mensajes claros en español y sugerencias correctivas (RNF-03).
 */
public class FriendlyException extends RuntimeException {
    private final int statusCode;
    private final String sugerencia;

    public FriendlyException(int statusCode, String mensaje, String sugerencia) {
        super(mensaje);
        this.statusCode = statusCode;
        this.sugerencia = sugerencia;
    }

    public int getStatusCode() {
        return statusCode;
    }

    public String getSugerencia() {
        return sugerencia;
    }
}
