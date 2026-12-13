package com.talkwiki.common;

import org.springframework.http.HttpStatus;

/** spec.xlsx Function 시트의 "반환값 · 오류 처리" 열에 나온 예외들. */
public final class Errors {

    private Errors() {
    }

    /** 403. 방 멤버가 아니거나 작성자가 아님. */
    public static class AccessDenied extends AppException {
        public AccessDenied(String message) {
            super(HttpStatus.FORBIDDEN, message);
        }
    }

    /** 400. CHECK 위반(23514) 등 입력 형식 오류. */
    public static class InvalidInputException extends AppException {
        public InvalidInputException(String message) {
            super(HttpStatus.BAD_REQUEST, message);
        }
    }

    /** FUNC-01: 아이디 UNIQUE 위반(23505). */
    public static class DuplicateLoginIdException extends AppException {
        public DuplicateLoginIdException() {
            super(HttpStatus.CONFLICT, "이미 쓰는 아이디입니다.");
        }
    }

    /** FUNC-02: 아이디 없음과 비밀번호 틀림을 구분하지 않음. */
    public static class LoginFailedException extends AppException {
        public LoginFailedException() {
            super(HttpStatus.UNAUTHORIZED, "아이디 또는 비밀번호가 올바르지 않습니다.");
        }
    }

    /** FUNC-04: 없는 초대 코드. */
    public static class RoomNotFoundException extends AppException {
        public RoomNotFoundException() {
            super(HttpStatus.NOT_FOUND, "방을 찾을 수 없습니다.");
        }
    }

    /** FUNC-04: 이미 멤버이거나 카톡 닉네임 중복(23505). */
    public static class AlreadyJoinedException extends AppException {
        public AlreadyJoinedException(String message) {
            super(HttpStatus.CONFLICT, message);
        }
    }

    /** FUNC-05: 같은 방에 같은 파일(해시)이 이미 DONE으로 있음(23505). */
    public static class DuplicateImportException extends AppException {
        public DuplicateImportException(String message) {
            super(HttpStatus.CONFLICT, message);
        }
    }

    /** FUNC-05: 다른 세션이 같은 파일을 가져오는 중이라 lock_timeout(55P03). */
    public static class ImportInProgressException extends AppException {
        public ImportInProgressException() {
            super(HttpStatus.CONFLICT, "다른 사람이 같은 파일을 가져오는 중입니다. 잠시 후 다시 시도해 주세요.");
        }
    }

    /** FUNC-05: 파일의 어느 줄이 형식에 맞지 않음. 줄 번호를 포함. */
    public static class ImportFormatException extends AppException {
        private final int lineNo;

        public ImportFormatException(int lineNo, String reason) {
            super(HttpStatus.BAD_REQUEST, lineNo + "번째 줄 " + reason);
            this.lineNo = lineNo;
        }

        public int lineNo() {
            return lineNo;
        }
    }

    /** FUNC-07: 같은 방 같은 제목(23505). */
    public static class DuplicateTitleException extends AppException {
        public DuplicateTitleException() {
            super(HttpStatus.CONFLICT, "이 방에 같은 제목의 문서가 이미 있습니다.");
        }
    }

    /** FUNC-08: QRY-15가 0행 = 다른 사람이 먼저 수정. */
    public static class VersionConflictException extends AppException {
        public VersionConflictException(String message) {
            super(HttpStatus.CONFLICT, message);
        }
    }

    /** FUNC-10: 없는 문서와 볼 권한이 없는 문서를 똑같이 404로 응답(존재 여부 숨김). */
    public static class PageNotFoundException extends AppException {
        public PageNotFoundException() {
            super(HttpStatus.NOT_FOUND, "문서를 찾을 수 없습니다.");
        }
    }

    /** FUNC-14: 수락할 PENDING 요청이 없음. */
    public static class RequestNotFoundException extends AppException {
        public RequestNotFoundException() {
            super(HttpStatus.NOT_FOUND, "수락할 친구 요청이 없습니다.");
        }
    }

    /** 교착 상태·직렬화 실패를 3번 재시도해도 실패. */
    public static class RetryExhaustedException extends AppException {
        public RetryExhaustedException() {
            super(HttpStatus.SERVICE_UNAVAILABLE, "요청이 몰려 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.");
        }
    }
}
