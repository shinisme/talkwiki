package com.talkwiki.common;

import org.springframework.http.HttpStatus;

/** 사용자에게 그대로 보여 줄 메시지와 HTTP 상태를 가진 예외. 서비스 계층의 모든 업무 오류의 부모. */
public class AppException extends RuntimeException {

    private final HttpStatus status;

    public AppException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
