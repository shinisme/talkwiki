package com.talkwiki.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * TEST-11(앱 수준): 교착(40P01)·직렬화 실패(40001)면 TxRetry가 트랜잭션 전체를 다시 실행하는지.
 * DB 없이 실행된다: ./gradlew test
 */
class TxRetryTest {

    private final TxRetry retry = new TxRetry();

    private static RuntimeException pgError(String sqlState) {
        // JdbcTemplate이 던지는 것과 같은 모양: Spring 예외 안에 PostgreSQL SQLException
        return new CannotAcquireLockException("ERROR: deadlock detected",
                new SQLException("deadlock detected", sqlState));
    }

    @Test
    void 교착이_두_번_나도_세번째에_성공하면_결과를_돌려준다() {
        AtomicInteger calls = new AtomicInteger();
        int result = retry.run(() -> {
            if (calls.incrementAndGet() <= 2) {
                throw pgError(SqlErrors.DEADLOCK);
            }
            return 42;
        });
        assertEquals(42, result);
        assertEquals(3, calls.get());
    }

    @Test
    void 직렬화_실패도_재시도한다() {
        AtomicInteger calls = new AtomicInteger();
        retry.run(() -> {
            if (calls.incrementAndGet() == 1) {
                throw pgError(SqlErrors.SERIALIZATION_FAILURE);
            }
            return 1;
        });
        assertEquals(2, calls.get());
    }

    @Test
    void 계속_교착이면_최초_1번_재시도_3번_뒤_RetryExhausted() {
        AtomicInteger calls = new AtomicInteger();
        assertThrows(Errors.RetryExhaustedException.class, () -> retry.run(() -> {
            calls.incrementAndGet();
            throw pgError(SqlErrors.DEADLOCK);
        }));
        assertEquals(4, calls.get());
    }

    @Test
    void UNIQUE_위반같은_다른_오류는_재시도하지_않는다() {
        AtomicInteger calls = new AtomicInteger();
        assertThrows(DataIntegrityViolationException.class, () -> retry.run(() -> {
            calls.incrementAndGet();
            throw new DataIntegrityViolationException("dup",
                    new SQLException("duplicate key", SqlErrors.UNIQUE_VIOLATION));
        }));
        assertEquals(1, calls.get());
    }
}
