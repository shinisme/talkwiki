package com.talkwiki.common;

import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * user-scenario 4.3 교착 상태 처리 (3): 교착(40P01)이나 직렬화 실패(40001)가 나면
 * 트랜잭션 전체를 최대 3번(100ms, 200ms, 400ms 대기) 다시 실행한다.
 * 반드시 @Transactional 메서드 "바깥"에서 호출해야 한다(트랜잭션 전체를 새로 시작해야 하므로).
 */
@Component
public class TxRetry {

    private static final Logger log = LoggerFactory.getLogger(TxRetry.class);
    private static final long[] BACKOFF_MS = {100, 200, 400};

    public <T> T run(Supplier<T> tx) {
        for (int attempt = 0; ; attempt++) {
            try {
                return tx.get();
            } catch (RuntimeException e) {
                boolean retryable = SqlErrors.is(e, SqlErrors.DEADLOCK)
                        || SqlErrors.is(e, SqlErrors.SERIALIZATION_FAILURE);
                if (!retryable) {
                    throw e;
                }
                if (attempt >= BACKOFF_MS.length) {
                    throw new Errors.RetryExhaustedException();
                }
                log.warn("트랜잭션 재시도 {}회차 (SQLSTATE {})", attempt + 1, SqlErrors.sqlState(e));
                sleep(BACKOFF_MS[attempt]);
            }
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }
}
