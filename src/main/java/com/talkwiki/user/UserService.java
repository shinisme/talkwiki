package com.talkwiki.user;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import com.talkwiki.common.Errors;
import com.talkwiki.common.LoginUser;
import com.talkwiki.common.SqlErrors;

@Service
public class UserService {

    /** seed.sql의 pgcrypto crypt(..., gen_salt('bf', 10))와 같은 cost */
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(10);
    private final UserRepository users;

    public UserService(UserRepository users) {
        this.users = users;
    }

    /** FUNC-01 signUp: 비밀번호를 BCrypt로 해시한 뒤 사용자를 추가한다. */
    public long signUp(String loginId, String rawPassword, String displayName) {
        if (rawPassword == null || rawPassword.length() < 8) {
            throw new Errors.InvalidInputException("비밀번호는 8자 이상이어야 합니다.");
        }
        try {
            return users.insert(loginId, encoder.encode(rawPassword), displayName == null ? "" : displayName.trim());
        } catch (DataIntegrityViolationException e) {
            if (SqlErrors.is(e, SqlErrors.UNIQUE_VIOLATION)) {
                throw new Errors.DuplicateLoginIdException();
            }
            if (SqlErrors.is(e, SqlErrors.CHECK_VIOLATION)) {
                throw new Errors.InvalidInputException("아이디는 영문 소문자·숫자·_ 4~30자, 이름은 빈칸일 수 없습니다.");
            }
            throw e;
        }
    }

    /** FUNC-02 login: 아이디 없음과 비밀번호 틀림을 구분하지 않는다. */
    public LoginUser login(String loginId, String rawPassword) {
        UserRepository.LoginRow row = users.findForLogin(loginId == null ? "" : loginId)
                .orElseThrow(Errors.LoginFailedException::new);
        if (rawPassword == null || !encoder.matches(rawPassword, row.passwordHash())) {
            throw new Errors.LoginFailedException();
        }
        return new LoginUser(row.userId(), loginId, row.displayName());
    }
}
