package com.talkwiki.common;

import java.sql.SQLException;

/**
 * Spring의 DataAccessException 안에 들어 있는 PostgreSQL SQLSTATE를 꺼낸다.
 * user-scenario 4.1: 23505(UNIQUE), 23514(CHECK), 23503(FK), 40P01(교착), 40001(직렬화 실패), 55P03(lock_timeout)
 */
public final class SqlErrors {

    public static final String UNIQUE_VIOLATION = "23505";
    public static final String CHECK_VIOLATION = "23514";
    public static final String FOREIGN_KEY_VIOLATION = "23503";
    public static final String DEADLOCK = "40P01";
    public static final String SERIALIZATION_FAILURE = "40001";
    public static final String LOCK_NOT_AVAILABLE = "55P03";

    private SqlErrors() {
    }

    public static String sqlState(Throwable e) {
        Throwable t = e;
        while (t != null) {
            if (t instanceof SQLException sql && sql.getSQLState() != null) {
                return sql.getSQLState();
            }
            t = t.getCause();
        }
        return null;
    }

    public static boolean is(Throwable e, String state) {
        return state.equals(sqlState(e));
    }

    /** UNIQUE 위반일 때 어떤 제약조건(인덱스)이 걸렸는지. 메시지에 이름이 들어 있다. */
    public static boolean violates(Throwable e, String constraintName) {
        Throwable t = e;
        while (t != null) {
            if (t.getMessage() != null && t.getMessage().contains(constraintName)) {
                return true;
            }
            t = t.getCause();
        }
        return false;
    }
}
