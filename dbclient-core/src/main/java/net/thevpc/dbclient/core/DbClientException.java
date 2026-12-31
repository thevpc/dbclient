package net.thevpc.dbclient.core;

/** Base runtime exception for dbclient core operations. */
public class DbClientException extends RuntimeException {
    public DbClientException(String message) {
        super(message);
    }

    public DbClientException(String message, Throwable cause) {
        super(message, cause);
    }
}
