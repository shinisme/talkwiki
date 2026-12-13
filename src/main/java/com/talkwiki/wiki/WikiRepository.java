package com.talkwiki.wiki;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import com.talkwiki.imports.KakaoParser;

@Repository
public class WikiRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public WikiRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record PageView(long pageId, long roomId, String title, Visibility visibility, int version,
                           long authorId, String content, String lastEditor, OffsetDateTime updatedAt) {
    }

    public record PageRow(long pageId, String title, Visibility visibility, int version,
                          OffsetDateTime updatedAt, String lastEditor) {
    }

    public record RevisionRow(int version, String editSummary, OffsetDateTime createdAt, String editor) {
    }

    public record SourceRow(long messageId, OffsetDateTime sentAt, String senderName, String content) {
    }

    /** QRY-11 위키 문서 추가 */
    public long insertPage(long roomId, String title, long authorId, Visibility visibility) {
        return jdbc.queryForObject("""
                INSERT INTO wiki_page (room_id, title, author_id, visibility, version)
                VALUES (:roomId, :title, :authorId, :visibility, 1)
                RETURNING page_id
                """,
                Map.of("roomId", roomId, "title", title, "authorId", authorId, "visibility", visibility.name()),
                Long.class);
    }

    /** QRY-12 문서 이력 추가 */
    public void insertRevision(long pageId, int version, String content, long editorId, String summary) {
        Map<String, Object> p = new HashMap<>();
        p.put("pageId", pageId);
        p.put("version", version);
        p.put("content", content);
        p.put("editorId", editorId);
        p.put("summary", summary);
        jdbc.update("""
                INSERT INTO page_revision (page_id, version, content, editor_id, edit_summary)
                VALUES (:pageId, :version, :content, :editorId, :summary)
                """, p);
    }

    /** QRY-13 근거 메시지 연결. INSERT … SELECT로 같은 방 메시지만 연결되므로 반환 행 수로 다른 방 메시지를 잡아낸다. */
    public int linkSources(long pageId, long userId, long roomId, Long[] messageIds) {
        return jdbc.update("""
                INSERT INTO page_source (page_id, message_id, added_by)
                SELECT :pageId, m.message_id, :userId
                FROM chat_message m
                WHERE m.message_id = ANY(:messageIds)
                  AND m.room_id = :roomId
                """,
                Map.of("pageId", pageId, "userId", userId, "roomId", roomId, "messageIds", messageIds));
    }

    /** QRY-14 문서 조회 + 권한 검사 (JOIN 4개 + EXISTS). 0행 = 없거나 볼 수 없음. */
    public Optional<PageView> findVisiblePage(long pageId, long viewerId) {
        return jdbc.query("""
                SELECT p.page_id, p.room_id, p.title, p.visibility, p.version,
                       p.author_id, r.content, u.display_name AS last_editor, r.created_at AS updated_at
                FROM wiki_page p
                JOIN room_member rm ON rm.room_id = p.room_id AND rm.user_id = :viewerId
                JOIN page_revision r ON r.page_id = p.page_id AND r.version = p.version
                JOIN users u ON u.user_id = r.editor_id
                WHERE p.page_id = :pageId
                  AND ( p.author_id = :viewerId
                        OR p.visibility = 'ROOM'
                        OR (p.visibility = 'FRIENDS' AND EXISTS (
                              SELECT 1 FROM friendship f
                              WHERE f.status = 'ACCEPTED'
                                AND f.user_a_id = LEAST(p.author_id, :viewerId)
                                AND f.user_b_id = GREATEST(p.author_id, :viewerId))) )
                """,
                Map.of("pageId", pageId, "viewerId", viewerId),
                (rs, i) -> new PageView(rs.getLong("page_id"), rs.getLong("room_id"), rs.getString("title"),
                        Visibility.valueOf(rs.getString("visibility")), rs.getInt("version"), rs.getLong("author_id"),
                        rs.getString("content"), rs.getString("last_editor"), ts(rs, "updated_at")))
                .stream().findFirst();
    }

    /** QRY-15 버전 조건부 수정 (낙관적 잠금). 0행 = 다른 사람이 먼저 수정. */
    public int bumpVersion(long pageId, int expectedVersion) {
        return jdbc.update("""
                UPDATE wiki_page
                SET version = version + 1
                WHERE page_id = :pageId
                  AND version = :expectedVersion
                """,
                Map.of("pageId", pageId, "expectedVersion", expectedVersion));
    }

    /** QRY-16 수정 이력 목록 */
    public List<RevisionRow> findRevisions(long pageId) {
        return jdbc.query("""
                SELECT r.version, r.edit_summary, r.created_at, u.display_name AS editor
                FROM page_revision r
                JOIN users u ON u.user_id = r.editor_id
                WHERE r.page_id = :pageId
                ORDER BY r.version DESC
                """,
                Map.of("pageId", pageId),
                (rs, i) -> new RevisionRow(rs.getInt("version"), rs.getString("edit_summary"),
                        ts(rs, "created_at"), rs.getString("editor")));
    }

    /** QRY-17 볼 수 있는 문서 목록 (CTE + JOIN) */
    public List<PageRow> findVisiblePages(long roomId, long viewerId) {
        return jdbc.query("""
                WITH visible AS (
                  SELECT p.page_id, p.title, p.visibility, p.version
                  FROM wiki_page p
                  WHERE p.room_id = :roomId
                    AND ( p.author_id = :viewerId
                          OR p.visibility = 'ROOM'
                          OR (p.visibility = 'FRIENDS' AND EXISTS (
                                SELECT 1 FROM friendship f
                                WHERE f.status = 'ACCEPTED'
                                  AND f.user_a_id = LEAST(p.author_id, :viewerId)
                                  AND f.user_b_id = GREATEST(p.author_id, :viewerId))) )
                )
                SELECT v.page_id, v.title, v.visibility, v.version,
                       r.created_at AS updated_at, u.display_name AS last_editor
                FROM visible v
                JOIN page_revision r ON r.page_id = v.page_id AND r.version = v.version
                JOIN users u ON u.user_id = r.editor_id
                ORDER BY r.created_at DESC
                """,
                Map.of("roomId", roomId, "viewerId", viewerId),
                (rs, i) -> new PageRow(rs.getLong("page_id"), rs.getString("title"),
                        Visibility.valueOf(rs.getString("visibility")), rs.getInt("version"),
                        ts(rs, "updated_at"), rs.getString("last_editor")));
    }

    /** QRY-18 공개 범위 변경 (작성자가 아니면 0행) */
    public int updateVisibility(long pageId, long userId, Visibility visibility) {
        return jdbc.update("""
                UPDATE wiki_page
                SET visibility = :visibility
                WHERE page_id = :pageId
                  AND author_id = :userId
                """,
                Map.of("pageId", pageId, "userId", userId, "visibility", visibility.name()));
    }

    /** [추가 질의] 문서 화면에 근거 메시지 보여 주기 */
    public List<SourceRow> findSources(long pageId) {
        return jdbc.query("""
                SELECT m.message_id, m.sent_at, m.sender_name, m.content
                FROM page_source s
                JOIN chat_message m ON m.message_id = s.message_id
                WHERE s.page_id = :pageId
                ORDER BY m.sent_at
                """,
                Map.of("pageId", pageId), WikiRepository::mapSource);
    }

    /** [추가 질의] 새 문서 화면에서 고른 메시지 미리 보기 (같은 방 것만) */
    public List<SourceRow> findMessagesInRoom(long roomId, Long[] messageIds) {
        return jdbc.query("""
                SELECT message_id, sent_at, sender_name, content
                FROM chat_message
                WHERE room_id = :roomId AND message_id = ANY(:ids)
                ORDER BY sent_at
                """,
                Map.of("roomId", roomId, "ids", messageIds), WikiRepository::mapSource);
    }

    private static SourceRow mapSource(ResultSet rs, int i) throws SQLException {
        return new SourceRow(rs.getLong("message_id"), ts(rs, "sent_at"), rs.getString("sender_name"),
                rs.getString("content"));
    }

    static OffsetDateTime ts(ResultSet rs, String col) throws SQLException {
        return rs.getTimestamp(col).toInstant().atZone(KakaoParser.SEOUL).toOffsetDateTime();
    }
}
