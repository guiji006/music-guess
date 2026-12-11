package com.guesssong.web;

/**
 * 接口层的三种业务异常，由 {@link ApiExceptionHandler} 转成 400/404/409。
 */
public final class ApiExceptions {

    private ApiExceptions() {
    }

    public static class BadRequestException extends RuntimeException {
        public BadRequestException(String message) {
            super(message);
        }
    }

    public static class NotFoundException extends RuntimeException {
        public NotFoundException(String message) {
            super(message);
        }
    }

    public static class ConflictException extends RuntimeException {
        public ConflictException(String message) {
            super(message);
        }
    }
}
