package com.talkwiki.common;

import jakarta.servlet.http.HttpSession;

/** 세션에 저장하는 로그인 사용자. 회원 기능은 REQ-01 범위(가입·로그인)만 구현한다. */
public record LoginUser(long userId, String loginId, String displayName) {

    public static final String SESSION_KEY = "loginUser";

    public static LoginUser from(HttpSession session) {
        return (LoginUser) session.getAttribute(SESSION_KEY);
    }
}
