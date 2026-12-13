package com.talkwiki.stats;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.talkwiki.imports.KakaoParser;
import com.talkwiki.room.RoomService;

/** FEAT-09 방 통계 */
@Service
public class StatsService {

    public record SenderStat(String senderName, String appUser, long messageCount, OffsetDateTime firstAt,
                             OffsetDateTime lastAt) {
    }

    public record MonthStat(OffsetDateTime month, long messageCount) {
    }

    public record RoomStats(List<SenderStat> bySender, List<MonthStat> byMonth, long senderTotal, long monthTotal) {
        /** 막대 길이 계산용(화면 전용) */
        public long maxSender() {
            return bySender.stream().mapToLong(SenderStat::messageCount).max().orElse(1);
        }

        public long maxMonth() {
            return byMonth.stream().mapToLong(MonthStat::messageCount).max().orElse(1);
        }
    }

    private final NamedParameterJdbcTemplate jdbc;
    private final RoomService roomService;

    public StatsService(NamedParameterJdbcTemplate jdbc, RoomService roomService) {
        this.jdbc = jdbc;
        this.roomService = roomService;
    }

    /**
     * FUNC-16 roomStats. REPEATABLE READ 읽기 전용 트랜잭션: QRY-23과 QRY-24가 같은 스냅샷을 보므로
     * 두 집계 사이에 가져오기가 커밋되어도 "보낸 사람별 합계 = 월별 합계"가 유지된다.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public RoomStats roomStats(long roomId, long viewerId) {
        roomService.requireMember(roomId, viewerId);                    // QRY-21
        Map<String, Long> p = Map.of("roomId", roomId);
        // QRY-23
        List<SenderStat> bySender = jdbc.query("""
                SELECT m.sender_name, u.display_name AS app_user,
                       COUNT(*) AS message_count,
                       MIN(m.sent_at) AS first_at, MAX(m.sent_at) AS last_at
                FROM chat_message m
                LEFT JOIN room_member rm ON rm.room_id = m.room_id AND rm.kakao_name = m.sender_name
                LEFT JOIN users u ON u.user_id = rm.user_id
                WHERE m.room_id = :roomId
                GROUP BY m.sender_name, u.display_name
                ORDER BY message_count DESC
                """, p,
                (rs, i) -> new SenderStat(rs.getString("sender_name"), rs.getString("app_user"),
                        rs.getLong("message_count"), ts(rs.getTimestamp("first_at")), ts(rs.getTimestamp("last_at"))));
        // QRY-24
        List<MonthStat> byMonth = jdbc.query("""
                SELECT date_trunc('month', sent_at) AS month, COUNT(*) AS message_count
                FROM chat_message
                WHERE room_id = :roomId
                GROUP BY date_trunc('month', sent_at)
                ORDER BY month
                """, p,
                (rs, i) -> new MonthStat(ts(rs.getTimestamp("month")), rs.getLong("message_count")));
        long senderTotal = bySender.stream().mapToLong(SenderStat::messageCount).sum();
        long monthTotal = byMonth.stream().mapToLong(MonthStat::messageCount).sum();
        return new RoomStats(bySender, byMonth, senderTotal, monthTotal);
    }

    private static OffsetDateTime ts(java.sql.Timestamp t) {
        return t.toInstant().atZone(KakaoParser.SEOUL).toOffsetDateTime();
    }
}
