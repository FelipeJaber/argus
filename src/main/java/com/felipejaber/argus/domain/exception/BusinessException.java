package com.felipejaber.argus.domain.exception;

import lombok.Getter;

/**
 * Violação de regra de negócio, com um código estável para o frontend tratar sem depender do texto.
 * O domínio não conhece HTTP: o {@code GlobalExceptionHandler} traduz o {@link Kind} para o status.
 */
@Getter
public class BusinessException extends RuntimeException {

    public enum Kind {
        BAD_REQUEST, UNAUTHORIZED, FORBIDDEN, NOT_FOUND, CONFLICT, UNPROCESSABLE, TOO_MANY_REQUESTS, SERVICE_UNAVAILABLE
    }

    private final Kind kind;
    private final String code;

    public BusinessException(Kind kind, String code, String message) {
        super(message);
        this.kind = kind;
        this.code = code;
    }

    public static BusinessException notFound(String resource) {
        return new BusinessException(Kind.NOT_FOUND, "NOT_FOUND", resource + " não encontrado(a).");
    }

    public static BusinessException unauthorized(String code, String message) {
        return new BusinessException(Kind.UNAUTHORIZED, code, message);
    }

    public static BusinessException forbidden(String code, String message) {
        return new BusinessException(Kind.FORBIDDEN, code, message);
    }

    public static BusinessException conflict(String code, String message) {
        return new BusinessException(Kind.CONFLICT, code, message);
    }

    public static BusinessException unprocessable(String code, String message) {
        return new BusinessException(Kind.UNPROCESSABLE, code, message);
    }

    public static BusinessException tooManyRequests(String code, String message) {
        return new BusinessException(Kind.TOO_MANY_REQUESTS, code, message);
    }
}
