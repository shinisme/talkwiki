package com.talkwiki.wiki;

import com.talkwiki.common.Errors;

/** wiki_page.visibility CHECK (visibility IN ('PRIVATE', 'FRIENDS', 'ROOM')) */
public enum Visibility {
    PRIVATE("나만 보기"),
    FRIENDS("친구 공개"),
    ROOM("방 전체");

    private final String label;

    Visibility(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static Visibility parse(String value) {
        try {
            return Visibility.valueOf(value);
        } catch (RuntimeException e) {
            throw new Errors.InvalidInputException("공개 범위가 올바르지 않습니다.");
        }
    }
}
