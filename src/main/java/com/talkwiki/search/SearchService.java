package com.talkwiki.search;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.talkwiki.common.Errors;
import com.talkwiki.imports.KakaoParser;
import com.talkwiki.room.RoomService;

/** FEAT-08 메시지 검색 */
@Service
public class SearchService {

    public record MessageRow(long messageId, OffsetDateTime sentAt, String senderName, String content) {
    }

    private final NamedParameterJdbcTemplate jdbc;
    private final RoomService roomService;

    public SearchService(NamedParameterJdbcTemplate jdbc, RoomService roomService) {
        this.jdbc = jdbc;
        this.roomService = roomService;
    }

    /** FUNC-15 searchMessages: QRY-21 → QRY-22. 키워드의 \, %, _는 이스케이프해 글자 그대로 찾는다. */
    @Transactional(readOnly = true)
    public List<MessageRow> searchMessages(long roomId, long viewerId, LocalDate from, LocalDate to, String keyword) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new Errors.InvalidInputException("시작일이 종료일보다 늦습니다.");
        }
        roomService.requireMember(roomId, viewerId);
        LocalDate f = from != null ? from : LocalDate.of(2000, 1, 1);
        LocalDate t = to != null ? to : LocalDate.of(2100, 1, 1);
        // QRY-22
        return jdbc.query("""
                SELECT message_id, sent_at, sender_name, content
                FROM chat_message
                WHERE room_id = :roomId
                  AND sent_at >= :fromTs AND sent_at < :toTs
                  AND content ILIKE '%' || :keyword || '%'
                ORDER BY sent_at DESC
                LIMIT 50
                """,
                Map.of("roomId", roomId,
                        "fromTs", f.atStartOfDay(KakaoParser.SEOUL).toOffsetDateTime(),
                        "toTs", t.plusDays(1).atStartOfDay(KakaoParser.SEOUL).toOffsetDateTime(),
                        "keyword", escapeLike(keyword == null ? "" : keyword.trim())),
                (rs, i) -> new MessageRow(rs.getLong("message_id"),
                        rs.getTimestamp("sent_at").toInstant().atZone(KakaoParser.SEOUL).toOffsetDateTime(),
                        rs.getString("sender_name"), rs.getString("content")));
    }

    /** PostgreSQL LIKE의 기본 이스케이프 문자는 역슬래시. */
    static String escapeLike(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
