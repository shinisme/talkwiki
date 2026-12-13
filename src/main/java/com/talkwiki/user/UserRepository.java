package com.talkwiki.user;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class UserRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public UserRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record UserRow(long userId, String loginId, String displayName) {
    }

    public record LoginRow(long userId, String passwordHash, String displayName) {
    }

    /** QRY-01 사용자 추가 */
    public long insert(String loginId, String passwordHash, String displayName) {
        return jdbc.queryForObject("""
                INSERT INTO users (login_id, password_hash, display_name)
                VALUES (:loginId, :passwordHash, :displayName)
                RETURNING user_id
                """,
                Map.of("loginId", loginId, "passwordHash", passwordHash, "displayName", displayName),
                Long.class);
    }

    /** QRY-02 로그인용 해시 조회 (display_name은 세션 표시용으로 함께 가져옴) */
    public Optional<LoginRow> findForLogin(String loginId) {
        List<LoginRow> rows = jdbc.query("""
                SELECT user_id, password_hash, display_name
                FROM users
                WHERE login_id = :loginId
                """,
                Map.of("loginId", loginId),
                (rs, i) -> new LoginRow(rs.getLong("user_id"), rs.getString("password_hash"), rs.getString("display_name")));
        return rows.stream().findFirst();
    }

    /** [추가 질의] 친구 요청 화면에서 아이디로 상대 찾기 */
    public Optional<UserRow> findByLoginId(String loginId) {
        List<UserRow> rows = jdbc.query("""
                SELECT user_id, login_id, display_name
                FROM users
                WHERE login_id = :loginId
                """,
                Map.of("loginId", loginId),
                (rs, i) -> new UserRow(rs.getLong("user_id"), rs.getString("login_id"), rs.getString("display_name")));
        return rows.stream().findFirst();
    }
}
