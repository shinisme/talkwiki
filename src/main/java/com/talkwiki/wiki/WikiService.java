package com.talkwiki.wiki;

import java.util.LinkedHashSet;
import java.util.List;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

import com.talkwiki.common.Errors;
import com.talkwiki.common.SqlErrors;
import com.talkwiki.room.RoomService;

@Service
public class WikiService {

    private final WikiRepository wiki;
    private final RoomService roomService;

    public WikiService(WikiRepository wiki, RoomService roomService) {
        this.wiki = wiki;
        this.roomService = roomService;
    }

    /**
     * FUNC-07 createPage. 한 트랜잭션: QRY-21 멤버 확인 → QRY-11 문서 → QRY-12 1번 이력 → QRY-13 근거 연결.
     * 근거 메시지 중 다른 방 것이 섞이면 연결 수가 요청 수와 달라지므로 전체 ROLLBACK(TEST-09).
     */
    @Transactional
    public long createPage(long roomId, long authorId, String title, String content, Visibility visibility,
                           List<Long> sourceMessageIds) {
        roomService.requireMember(roomId, authorId);
        String cleanTitle = title == null ? "" : title.trim();
        if (cleanTitle.isEmpty() || cleanTitle.length() > 100) {
            throw new Errors.InvalidInputException("제목은 1~100자로 입력해 주세요.");
        }
        long pageId;
        try {
            pageId = wiki.insertPage(roomId, cleanTitle, authorId, visibility);
            wiki.insertRevision(pageId, 1, content == null ? "" : content, authorId, "처음 작성");
        } catch (DataIntegrityViolationException e) {
            if (SqlErrors.is(e, SqlErrors.UNIQUE_VIOLATION)) {
                throw new Errors.DuplicateTitleException();
            }
            if (SqlErrors.is(e, SqlErrors.CHECK_VIOLATION)) {
                throw new Errors.InvalidInputException("본문이 너무 깁니다(50,000자 이하).");
            }
            throw e;
        }
        Long[] ids = distinct(sourceMessageIds);
        if (ids.length > 0) {
            int linked = wiki.linkSources(pageId, authorId, roomId, ids);
            if (linked != ids.length) {
                throw new Errors.InvalidInputException(
                        "근거 메시지 " + ids.length + "개 중 " + (ids.length - linked)
                                + "개가 이 방의 메시지가 아닙니다. 문서를 만들지 않았습니다.");
            }
        }
        return pageId;
    }

    /**
     * FUNC-08 updatePage. 한 트랜잭션: QRY-14 권한 확인 → QRY-15 버전 조건부 UPDATE → QRY-12 새 이력.
     * QRY-15가 0행이면 ROLLBACK 후 VersionConflictException (메시지에 누가 몇 번째 버전으로 고쳤는지).
     */
    @Transactional
    public int updatePage(long pageId, long editorId, int expectedVersion, String content, String summary) {
        wiki.findVisiblePage(pageId, editorId).orElseThrow(Errors.PageNotFoundException::new);
        int updated = wiki.bumpVersion(pageId, expectedVersion);
        if (updated == 0) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            WikiRepository.PageView latest = wiki.findVisiblePage(pageId, editorId)
                    .orElseThrow(Errors.PageNotFoundException::new);
            throw new Errors.VersionConflictException(latest.lastEditor() + "님이 먼저 수정했습니다 (버전 "
                    + latest.version() + "). 최신 내용을 확인하고 다시 저장해 주세요.");
        }
        int newVersion = expectedVersion + 1;
        String cleanSummary = summary == null || summary.isBlank() ? null : summary.trim();
        if (cleanSummary != null && cleanSummary.length() > 200) {
            cleanSummary = cleanSummary.substring(0, 200);
        }
        try {
            wiki.insertRevision(pageId, newVersion, content == null ? "" : content, editorId, cleanSummary);
        } catch (DataIntegrityViolationException e) {
            if (SqlErrors.is(e, SqlErrors.CHECK_VIOLATION)) {
                throw new Errors.InvalidInputException("본문이 너무 깁니다(50,000자 이하).");
            }
            throw e;
        }
        return newVersion;
    }

    /** FUNC-09 listRevisions: QRY-14 권한 확인 후 QRY-16 */
    @Transactional(readOnly = true)
    public List<WikiRepository.RevisionRow> listRevisions(long pageId, long viewerId) {
        wiki.findVisiblePage(pageId, viewerId).orElseThrow(Errors.PageNotFoundException::new);
        return wiki.findRevisions(pageId);
    }

    /** FUNC-10 getPage: QRY-14. 0행이면 '없음'으로 응답해 존재 여부를 숨긴다. */
    @Transactional(readOnly = true)
    public WikiRepository.PageView getPage(long pageId, long viewerId) {
        return wiki.findVisiblePage(pageId, viewerId).orElseThrow(Errors.PageNotFoundException::new);
    }

    /** FUNC-11 listVisiblePages: QRY-21 → QRY-17 */
    @Transactional(readOnly = true)
    public List<WikiRepository.PageRow> listVisiblePages(long roomId, long viewerId) {
        roomService.requireMember(roomId, viewerId);
        return wiki.findVisiblePages(roomId, viewerId);
    }

    /** FUNC-12 changeVisibility: QRY-18. 작성자가 아니면 0행 → AccessDenied. */
    public void changeVisibility(long pageId, long userId, Visibility visibility) {
        if (wiki.updateVisibility(pageId, userId, visibility) == 0) {
            throw new Errors.AccessDenied("공개 범위는 문서를 만든 사람만 바꿀 수 있습니다.");
        }
    }

    @Transactional(readOnly = true)
    public List<WikiRepository.SourceRow> sources(long pageId) {
        return wiki.findSources(pageId);
    }

    @Transactional(readOnly = true)
    public List<WikiRepository.SourceRow> previewMessages(long roomId, long viewerId, List<Long> ids) {
        roomService.requireMember(roomId, viewerId);
        Long[] arr = distinct(ids);
        return arr.length == 0 ? List.of() : wiki.findMessagesInRoom(roomId, arr);
    }

    private static Long[] distinct(List<Long> ids) {
        return ids == null ? new Long[0] : new LinkedHashSet<>(ids).toArray(Long[]::new);
    }
}
