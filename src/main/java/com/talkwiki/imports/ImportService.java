package com.talkwiki.imports;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.talkwiki.common.AppException;
import com.talkwiki.common.Errors;
import com.talkwiki.common.SqlErrors;
import com.talkwiki.room.RoomService;

/**
 * FEAT-03 대화 가져오기.
 * importChat(FUNC-05)의 트랜잭션: QRY-21 → QRY-07(RUNNING) → QRY-08 × n(1,000건 batch) → QRY-09(DONE) → COMMIT.
 * 한 줄이라도 틀리면 전체 ROLLBACK 후, recordImportFailure(FUNC-06)가 새 트랜잭션(REQUIRES_NEW)으로 실패만 기록한다.
 */
@Service
public class ImportService {

    private static final Logger log = LoggerFactory.getLogger(ImportService.class);
    private static final int BATCH_SIZE = 1000;
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("M/d HH:mm");

    private final ImportRepository imports;
    private final RoomService roomService;
    private final ImportService self;          // @Transactional 프록시를 거치기 위한 자기 참조
    private final long batchDelayMs;

    public ImportService(ImportRepository imports, RoomService roomService, @Lazy ImportService self,
                         @Value("${talkwiki.import.batch-delay-ms:0}") long batchDelayMs) {
        this.imports = imports;
        this.roomService = roomService;
        this.self = self;
        this.batchDelayMs = batchDelayMs;
    }

    /**
     * FUNC-05 importChat. 트랜잭션 경계는 doImport(@Transactional)에 있고, 이 메서드는 그 바깥에서
     * 해시 계산과 오류 번역, 실패 기록을 맡는다(롤백된 트랜잭션 안에서는 실패를 기록할 수 없으므로).
     */
    public int importChat(long roomId, long userId, String fileName, byte[] file) {
        if (file == null || file.length == 0) {
            throw new Errors.InvalidInputException("빈 파일입니다.");
        }
        String safeName = fileName == null || fileName.isBlank() ? "upload.txt" : fileName;
        if (safeName.length() > 200) {
            safeName = safeName.substring(safeName.length() - 200);
        }
        String hash = sha256(file);
        try {
            return self.doImport(roomId, userId, safeName, hash, file);
        } catch (Errors.ImportFormatException e) {
            // 예: "1503번째 줄 시간 형식 오류: 오후 25:61" → import_job.error_message
            self.recordImportFailure(roomId, userId, safeName, hash, e.getMessage());
            throw new Errors.InvalidInputException(e.getMessage() + ". 아무 메시지도 저장하지 않았습니다.");
        } catch (DataIntegrityViolationException e) {
            if (SqlErrors.is(e, SqlErrors.UNIQUE_VIOLATION) && SqlErrors.violates(e, "uq_import_job_room_file")) {
                String detail = imports.findDoneJob(roomId, hash)
                        .map(j -> " (" + j.startedAt().format(WHEN) + ", " + j.uploader() + ")")
                        .orElse("");
                throw new Errors.DuplicateImportException("이미 가져온 파일입니다" + detail + ".");
            }
            throw e;
        } catch (DataAccessException e) {
            if (SqlErrors.is(e, SqlErrors.LOCK_NOT_AVAILABLE)) {
                throw new Errors.ImportInProgressException();
            }
            if (e instanceof DataAccessResourceFailureException) {
                throw connectionLost(e);
            }
            throw e;
        } catch (TransactionException e) {
            // 연결이 끊긴 뒤 ROLLBACK 자체도 실패하면 TransactionSystemException. DB는 이미 자동 ROLLBACK한 상태.
            throw connectionLost(e);
        }
    }

    /** SC-03(b)/TEST-03: COMMIT 전에 연결이 끊기면 PostgreSQL이 트랜잭션 전체를 ROLLBACK한다. */
    private AppException connectionLost(Exception e) {
        log.warn("가져오기 중 DB 연결이 끊김 — 커밋 전이므로 전체 롤백됨: {}", e.getMessage());
        return new AppException(HttpStatus.SERVICE_UNAVAILABLE,
                "가져오는 도중 DB 연결이 끊겨 작업을 취소했습니다. 커밋 전이라 아무 메시지도 저장되지 않았습니다. 같은 파일을 다시 올려 주세요.");
    }

    /** 가져오기 트랜잭션 본체 (READ COMMITTED, lock_timeout 5s). 예외가 나면 Spring이 전체를 ROLLBACK한다. */
    @Transactional
    public int doImport(long roomId, long userId, String fileName, String hash, byte[] file) {
        imports.setLocalLockTimeout();
        roomService.requireMember(roomId, userId);                                   // QRY-21
        long jobId = imports.insertRunningJob(roomId, userId, fileName, hash);       // QRY-07

        List<KakaoParser.ParsedMessage> batch = new ArrayList<>(BATCH_SIZE);
        KakaoParser.Result result = KakaoParser.parse(file, m -> {
            batch.add(m);
            if (batch.size() == BATCH_SIZE) {
                imports.insertMessages(roomId, jobId, batch);                        // QRY-08
                batch.clear();
                pauseForDemo();
            }
        });
        if (!batch.isEmpty()) {
            imports.insertMessages(roomId, jobId, batch);
        }
        if (result.messageCount() == 0) {
            throw new Errors.ImportFormatException(1, "카톡 대화 내보내기 형식이 아닙니다(메시지 0건)");
        }
        imports.markDone(jobId, result.totalLines(), result.messageCount());       // QRY-09
        log.info("가져오기 완료 room={} job={} 메시지 {}건", roomId, jobId, result.messageCount());
        return result.messageCount();
    }

    /** FUNC-06 recordImportFailure: 본 트랜잭션이 롤백된 뒤 실패 기록만 별도 트랜잭션으로 남긴다. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordImportFailure(long roomId, long userId, String fileName, String fileHash, String error) {
        try {
            imports.insertFailedJob(roomId, userId, fileName, fileHash, error);    // QRY-10
        } catch (RuntimeException e) {
            log.error("가져오기 실패 기록을 남기지 못함: {}", error, e);
        }
    }

    @Transactional(readOnly = true)
    public List<ImportRepository.JobRow> recentJobs(long roomId) {
        return imports.recentJobs(roomId);
    }

    /** 시연용: application.yml의 talkwiki.import.batch-delay-ms만큼 batch 사이에 쉰다(TEST-03 중단 시연). */
    private void pauseForDemo() {
        if (batchDelayMs <= 0) {
            return;
        }
        try {
            Thread.sleep(batchDelayMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    static String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
