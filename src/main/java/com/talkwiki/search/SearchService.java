package com.talkwiki.search;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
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

    /** 검색 결과 정렬. 화면에서 받은 값은 이 enum으로만 바꿔서, SQL에 사용자 입력이 그대로 들어가지 않는다. */
    public enum Sort {
        NEWEST("최신순", "sent_at DESC, message_id DESC"),
        OLDEST("오래된순", "sent_at ASC, message_id ASC"),
        SENDER("보낸 사람순", "sender_name ASC, sent_at DESC, message_id DESC");

        public final String label;
        final String orderBy;   // message_id를 마지막에 둬서 같은 시각 메시지도 페이지마다 순서가 고정된다

        Sort(String label, String orderBy) {
            this.label = label;
            this.orderBy = orderBy;
        }

        /** 모르는 값·빈 값은 최신순. */
        public static Sort parse(String s) {
            if (s != null) {
                for (Sort v : values()) {
                    if (v.name().equalsIgnoreCase(s.trim())) {
                        return v;
                    }
                }
            }
            return NEWEST;
        }
    }

    /** 한 페이지 결과. page는 1부터. */
    public record SearchPage(List<MessageRow> rows, long total, int page, int size, Sort sort) {
        public int totalPages() {
            return (int) Math.max(1, (total + size - 1) / size);
        }

        public long firstNo() {
            return total == 0 ? 0 : (long) (page - 1) * size + 1;
        }

        public long lastNo() {
            return (long) (page - 1) * size + rows.size();
        }

        public boolean hasPrev() {
            return page > 1;
        }

        public boolean hasNext() {
            return page < totalPages();
        }
    }

    public static final int PAGE_SIZE = 20;

    /**
     * FUNC-15 searchMessages: QRY-21 → QRY-33(조건에 맞는 전체 건수) → QRY-22(정렬 + LIMIT/OFFSET 한 페이지).
     * 키워드의 \, %, _는 이스케이프해 글자 그대로 찾는다.
     * REPEATABLE READ 읽기 전용: 건수와 페이지가 같은 스냅샷을 보므로 그사이 가져오기가 커밋돼도 "결과 N건"과 목록이 어긋나지 않는다.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public SearchPage searchMessages(long roomId, long viewerId, LocalDate from, LocalDate to, String keyword,
                                     Sort sort, int page) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new Errors.InvalidInputException("시작일이 종료일보다 늦습니다.");
        }
        roomService.requireMember(roomId, viewerId);
        Sort order = sort != null ? sort : Sort.NEWEST;
        LocalDate f = from != null ? from : LocalDate.of(2000, 1, 1);
        LocalDate t = to != null ? to : LocalDate.of(2100, 1, 1);
        Map<String, Object> params = new HashMap<>();
        params.put("roomId", roomId);
        params.put("fromTs", f.atStartOfDay(KakaoParser.SEOUL).toOffsetDateTime());
        params.put("toTs", t.plusDays(1).atStartOfDay(KakaoParser.SEOUL).toOffsetDateTime());
        params.put("keyword", escapeLike(keyword == null ? "" : keyword.trim()));

        // QRY-33 조건에 맞는 전체 건수 (페이지 수 계산)
        Long total = jdbc.queryForObject("""
                SELECT count(*)
                FROM chat_message
                WHERE room_id = :roomId
                  AND sent_at >= :fromTs AND sent_at < :toTs
                  AND content ILIKE '%' || :keyword || '%'
                """, params, Long.class);
        long n = total == null ? 0 : total;
        int last = (int) Math.max(1, (n + PAGE_SIZE - 1) / PAGE_SIZE);
        int p = Math.min(Math.max(page, 1), last);   // 범위 밖 페이지는 첫/마지막 페이지로
        params.put("limit", PAGE_SIZE);
        params.put("offset", (p - 1) * PAGE_SIZE);

        // QRY-22 한 페이지. ORDER BY에는 enum의 고정 문자열만 붙인다(사용자 입력 아님), 값은 모두 바인딩.
        String qry22 = """
                SELECT message_id, sent_at, sender_name, content
                FROM chat_message
                WHERE room_id = :roomId
                  AND sent_at >= :fromTs AND sent_at < :toTs
                  AND content ILIKE '%' || :keyword || '%'
                """ + "ORDER BY " + order.orderBy + "\nLIMIT :limit OFFSET :offset";
        List<MessageRow> rows = jdbc.query(qry22, params,
                (rs, i) -> new MessageRow(rs.getLong("message_id"),
                        rs.getTimestamp("sent_at").toInstant().atZone(KakaoParser.SEOUL).toOffsetDateTime(),
                        rs.getString("sender_name"), rs.getString("content")));
        return new SearchPage(rows, n, p, PAGE_SIZE, order);
    }

    /** PostgreSQL LIKE의 기본 이스케이프 문자는 역슬래시. */
    static String escapeLike(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
