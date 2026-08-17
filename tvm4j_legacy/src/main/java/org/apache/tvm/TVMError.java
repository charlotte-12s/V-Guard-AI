package org.apache.tvm;

public class TVMError extends RuntimeException {
    public TVMError(String message) {
        super(message);
    }

    public TVMError(String message, Throwable cause) {
        super(message, cause);
    }
}
