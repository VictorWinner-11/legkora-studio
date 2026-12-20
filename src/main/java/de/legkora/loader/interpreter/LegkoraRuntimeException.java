package de.legkora.loader.interpreter;

public class LegkoraRuntimeException extends RuntimeException {

    public LegkoraRuntimeException(String message) {
        super(message);
    }

    public LegkoraRuntimeException(String message, Throwable cause) {
        super(message, cause);
    }
}
