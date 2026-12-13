package com.talkwiki.friend;

import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.talkwiki.common.Errors;
import com.talkwiki.user.UserRepository;

/** FEAT-07 친구 관리 */
@Service
public class FriendService {

    public record FriendRow(long userId, String loginId, String displayName, String status, boolean requestedByMe) {
    }

    private final NamedParameterJdbcTemplate jdbc;
    private final UserRepository users;

    public FriendService(NamedParameterJdbcTemplate jdbc, UserRepository users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    /** FUNC-13 requestFriend: QRY-19. 작은 id를 user_a_id로. 이미 있으면 아무것도 안 함. */
    public void requestFriend(long userId, long targetId) {
        if (userId == targetId) {
            throw new Errors.InvalidInputException("자기 자신에게는 친구 요청을 보낼 수 없습니다.");
        }
        jdbc.update("""
                INSERT INTO friendship (user_a_id, user_b_id, requested_by, status)
                VALUES (LEAST(:userId, :targetId), GREATEST(:userId, :targetId), :userId, 'PENDING')
                ON CONFLICT (user_a_id, user_b_id) DO NOTHING
                """,
                Map.of("userId", userId, "targetId", targetId));
    }

    public UserRepository.UserRow findUser(String loginId) {
        return users.findByLoginId(loginId == null ? "" : loginId.trim())
                .orElseThrow(() -> new Errors.InvalidInputException("그런 아이디의 사용자가 없습니다."));
    }

    /** FUNC-14 acceptFriend: QRY-20. 내가 받은 PENDING 요청만. */
    public void acceptFriend(long userId, long requesterId) {
        int n = jdbc.update("""
                UPDATE friendship
                SET status = 'ACCEPTED', accepted_at = now()
                WHERE user_a_id = LEAST(:userId, :requesterId)
                  AND user_b_id = GREATEST(:userId, :requesterId)
                  AND requested_by = :requesterId
                  AND status = 'PENDING'
                """,
                Map.of("userId", userId, "requesterId", requesterId));
        if (n == 0) {
            throw new Errors.RequestNotFoundException();
        }
    }

    /** [추가 질의] 내 친구·요청 목록 */
    @Transactional(readOnly = true)
    public List<FriendRow> myFriends(long userId) {
        return jdbc.query("""
                SELECT u.user_id, u.login_id, u.display_name, f.status,
                       (f.requested_by = :userId) AS requested_by_me
                FROM friendship f
                JOIN users u ON u.user_id = CASE WHEN f.user_a_id = :userId THEN f.user_b_id ELSE f.user_a_id END
                WHERE :userId IN (f.user_a_id, f.user_b_id)
                ORDER BY f.status, u.display_name
                """,
                Map.of("userId", userId),
                (rs, i) -> new FriendRow(rs.getLong("user_id"), rs.getString("login_id"), rs.getString("display_name"),
                        rs.getString("status"), rs.getBoolean("requested_by_me")));
    }
}
