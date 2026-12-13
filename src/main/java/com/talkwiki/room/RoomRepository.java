package com.talkwiki.room;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class RoomRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public RoomRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record MemberRow(long memberId, String role, String kakaoName) {
    }

    public record MyRoomRow(long roomId, String name, String inviteCode, String role, String kakaoName,
                            long memberCount) {
    }

    /** QRY-03 방 추가 */
    public long insertRoom(String name, String inviteCode, long ownerId) {
        return jdbc.queryForObject("""
                INSERT INTO chat_room (name, invite_code, created_by)
                VALUES (:name, :inviteCode, :ownerId)
                RETURNING room_id
                """,
                Map.of("name", name, "inviteCode", inviteCode, "ownerId", ownerId), Long.class);
    }

    /** QRY-04 방장 등록 */
    public void insertOwner(long roomId, long userId, String kakaoName) {
        Map<String, Object> p = new HashMap<>();
        p.put("roomId", roomId);
        p.put("userId", userId);
        p.put("kakaoName", kakaoName);
        jdbc.update("""
                INSERT INTO room_member (room_id, user_id, role, kakao_name)
                VALUES (:roomId, :userId, 'OWNER', :kakaoName)
                """, p);
    }

    /** QRY-05 초대 코드로 방 찾기 */
    public Optional<Long> findRoomIdByInviteCode(String inviteCode) {
        List<Long> ids = jdbc.query("""
                SELECT room_id, name
                FROM chat_room
                WHERE invite_code = :inviteCode
                """,
                Map.of("inviteCode", inviteCode), (rs, i) -> rs.getLong("room_id"));
        return ids.stream().findFirst();
    }

    /** QRY-06 방 멤버 추가 */
    public long insertMember(long roomId, long userId, String kakaoName) {
        Map<String, Object> p = new HashMap<>();
        p.put("roomId", roomId);
        p.put("userId", userId);
        p.put("kakaoName", kakaoName);
        return jdbc.queryForObject("""
                INSERT INTO room_member (room_id, user_id, role, kakao_name)
                VALUES (:roomId, :userId, 'MEMBER', :kakaoName)
                RETURNING member_id
                """, p, Long.class);
    }

    /** QRY-21 방 멤버 확인. 0행이면 접근 거부. */
    public Optional<MemberRow> findMember(long roomId, long userId) {
        List<MemberRow> rows = jdbc.query("""
                SELECT member_id, role, kakao_name
                FROM room_member
                WHERE room_id = :roomId AND user_id = :userId
                """,
                Map.of("roomId", roomId, "userId", userId),
                (rs, i) -> new MemberRow(rs.getLong("member_id"), rs.getString("role"), rs.getString("kakao_name")));
        return rows.stream().findFirst();
    }

    /** [추가 질의] 내 방 목록 (idx_room_member_user 사용) */
    public List<MyRoomRow> findMyRooms(long userId) {
        return jdbc.query("""
                SELECT r.room_id, r.name, r.invite_code, rm.role, rm.kakao_name,
                       (SELECT COUNT(*) FROM room_member x WHERE x.room_id = r.room_id) AS member_count
                FROM room_member rm
                JOIN chat_room r ON r.room_id = rm.room_id
                WHERE rm.user_id = :userId
                ORDER BY r.room_id
                """,
                Map.of("userId", userId),
                (rs, i) -> new MyRoomRow(rs.getLong("room_id"), rs.getString("name"), rs.getString("invite_code"),
                        rs.getString("role"), rs.getString("kakao_name"), rs.getLong("member_count")));
    }

    /** [추가 질의] 방 이름 (방 화면 제목용) */
    public String findRoomName(long roomId) {
        return jdbc.queryForObject("SELECT name FROM chat_room WHERE room_id = :roomId",
                Map.of("roomId", roomId), String.class);
    }
}
