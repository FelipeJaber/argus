package com.felipejaber.argus.infra.config.security;

public class InvalidTokenException extends RuntimeException {

    public InvalidTokenException(String msg, Throwable cause) {
        super(msg, cause);
    }

    public InvalidTokenException(String msg) {
        super(msg);
    }
}
