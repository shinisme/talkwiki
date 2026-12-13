package com.talkwiki.room;

import java.security.SecureRandom;
import java.util.List;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.talkwiki.common.Errors;
import com.talkwiki.common.SqlErrors;

@Service
public class RoomService {

    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private final SecureRandom random = new SecureRandom();
    private final RoomRepository rooms;
    private final TransactionTemplate tx;

    public RoomService(RoomRepository rooms, TransactionTemplate tx) {
        this.rooms = rooms;
        this.tx = tx;
    }

    /**
     * FUNC-03 createRoom: 방(QRY-03)과 방장(QRY-04)을 한 트랜잭션으로 만든다.
     * 초대 코드가 겹치면(23505) 트랜잭션 전체를 새 코드로 최대 3회 다시 실행한다.
     */
    public long createRoom(long ownerId, String name, String kakaoName) {
        String cleanKakao = blankToNull(kakaoName);
        for (int attempt = 1; ; attempt++) {
            String code = newInviteCode();
            try {
                return tx.execute(status -> {
                    long roomId = rooms.insertRoom(name == null ? "" : name.trim(), code, ownerId);
                    rooms.insertOwner(roomId, ownerId, cleanKakao);
                    return roomId;
                });
            } catch (DataIntegrityViolationException e) {
                if (SqlErrors.is(e, SqlErrors.UNIQUE_VIOLATION) && SqlErrors.violates(e, "invite_code") && attempt < 3) {
                    continue;
                }
                if (SqlErrors.is(e, SqlErrors.CHECK_VIOLATION)) {
                    throw new Errors.InvalidInputException("방 이름을 입력해 주세요.");
                }
                throw e;
            }
        }
    }

    /** FUNC-04 joinByInviteCode: 초대 코드로 방을 찾고(QRY-05) MEMBER로 등록한다(QRY-06). */
    public long joinByInviteCode(long userId, String inviteCode, String kakaoName) {
        long roomId = rooms.findRoomIdByInviteCode(inviteCode == null ? "" : inviteCode.trim().toUpperCase())
                .orElseThrow(Errors.RoomNotFoundException::new);
        try {
            rooms.insertMember(roomId, userId, blankToNull(kakaoName));
            return roomId;
        } catch (DataIntegrityViolationException e) {
            if (SqlErrors.is(e, SqlErrors.UNIQUE_VIOLATION)) {
                if (SqlErrors.violates(e, "kakao_name")) {
                    throw new Errors.AlreadyJoinedException("이 방에서 이미 쓰는 카톡 닉네임입니다.");
                }
                throw new Errors.AlreadyJoinedException("이미 참여한 방입니다.");
            }
            throw e;
        }
    }

    @Transactional(readOnly = true)
    public List<RoomRepository.MyRoomRow> myRooms(long userId) {
        return rooms.findMyRooms(userId);
    }

    /** QRY-21. 방 멤버가 아니면 AccessDenied. 다른 서비스도 이 메서드로 확인한다. */
    public RoomRepository.MemberRow requireMember(long roomId, long userId) {
        return rooms.findMember(roomId, userId)
                .orElseThrow(() -> new Errors.AccessDenied("이 방의 멤버가 아닙니다."));
    }

    public String roomName(long roomId) {
        return rooms.findRoomName(roomId);
    }

    private String newInviteCode() {
        StringBuilder sb = new StringBuilder(8);
        for (int i = 0; i < 8; i++) {
            sb.append(CODE_CHARS.charAt(random.nextInt(CODE_CHARS.length())));
        }
        return sb.toString();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
