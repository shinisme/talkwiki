package com.talkwiki.imports;

import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ImportRepository {

    private final NamedParameterJdbcTemplate jdbc;
    private final JdbcTemplate plain;

    public ImportRepository(NamedParameterJdbcTemplate jdbc, JdbcTemplate plain) {
        this.jdbc = jdbc;
        this.plain = plain;
    }

    public record JobRow(long jobId, String fileName, String status, Integer importedCount, String errorMessage,
                         String uploader, OffsetDateTime startedAt) {
    }

    /** 가져오기 트랜잭션 안에서만 유효: 같은 파일을 다른 세션이 잡고 있으면 5초만 기다린다. */
    public void setLocalLockTimeout() {
        plain.execute("SET LOCAL lock_timeout = '5s'");
    }

    /** QRY-07 가져오기 작업 시작 */
    public long insertRunningJob(long roomId, long userId, String fileName, String fileHash) {
        return jdbc.queryForObject("""
                INSERT INTO import_job (room_id, uploaded_by, file_name, file_hash, status)
                VALUES (:roomId, :userId, :fileName, :fileHash, 'RUNNING')
                RETURNING job_id
                """,
                Map.of("roomId", roomId, "userId", userId, "fileName", fileName, "fileHash", fileHash),
                Long.class);
    }

    /** QRY-08 메시지 일괄 추가 (같은 PreparedStatement를 줄마다 재사용, JdbcTemplate.batchUpdate) */
    public void insertMessages(long roomId, long jobId, List<KakaoParser.ParsedMessage> batch) {
        plain.batchUpdate("""
                INSERT INTO chat_message (room_id, job_id, line_no, sent_at, sender_name, content)
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                batch, batch.size(), (ps, m) -> {
                    ps.setLong(1, roomId);
                    ps.setLong(2, jobId);
                    ps.setInt(3, m.lineNo());
                    ps.setObject(4, m.sentAt());
                    ps.setString(5, m.senderName());
                    ps.setString(6, m.content());
                });
    }

    /** QRY-09 가져오기 완료 처리 */
    public int markDone(long jobId, int totalLines, int importedCount) {
        return jdbc.update("""
                UPDATE import_job
                SET status = 'DONE', total_lines = :totalLines,
                    imported_count = :importedCount, finished_at = now()
                WHERE job_id = :jobId AND status = 'RUNNING'
                """,
                Map.of("jobId", jobId, "totalLines", totalLines, "importedCount", importedCount));
    }

    /** QRY-10 가져오기 실패 기록 */
    public void insertFailedJob(long roomId, long userId, String fileName, String fileHash, String error) {
        jdbc.update("""
                INSERT INTO import_job (room_id, uploaded_by, file_name, file_hash,
                                        status, error_message, finished_at)
                VALUES (:roomId, :userId, :fileName, :fileHash,
                        'FAILED', :errorMessage, now())
                """,
                Map.of("roomId", roomId, "userId", userId, "fileName", fileName, "fileHash", fileHash,
                        "errorMessage", error.length() > 500 ? error.substring(0, 500) : error));
    }

    /** [추가 질의] "이미 가져온 파일입니다 (11/30 14:02, 신승연)" 안내용 */
    public Optional<JobRow> findDoneJob(long roomId, String fileHash) {
        return jdbc.query("""
                SELECT j.job_id, j.file_name, j.status, j.imported_count, j.error_message,
                       u.display_name AS uploader, j.started_at
                FROM import_job j
                JOIN users u ON u.user_id = j.uploaded_by
                WHERE j.room_id = :roomId AND j.file_hash = :fileHash AND j.status = 'DONE'
                """,
                Map.of("roomId", roomId, "fileHash", fileHash), ImportRepository::mapJob).stream().findFirst();
    }

    /** [추가 질의] 방 화면의 최근 가져오기 기록 */
    public List<JobRow> recentJobs(long roomId) {
        return jdbc.query("""
                SELECT j.job_id, j.file_name, j.status, j.imported_count, j.error_message,
                       u.display_name AS uploader, j.started_at
                FROM import_job j
                JOIN users u ON u.user_id = j.uploaded_by
                WHERE j.room_id = :roomId
                ORDER BY j.job_id DESC
                LIMIT 10
                """,
                Map.of("roomId", roomId), ImportRepository::mapJob);
    }

    private static JobRow mapJob(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        Timestamp started = rs.getTimestamp("started_at");
        return new JobRow(rs.getLong("job_id"), rs.getString("file_name"), rs.getString("status"),
                (Integer) rs.getObject("imported_count"), rs.getString("error_message"), rs.getString("uploader"),
                started.toInstant().atZone(KakaoParser.SEOUL).toOffsetDateTime());
    }
}
