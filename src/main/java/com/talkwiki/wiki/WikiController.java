package com.talkwiki.wiki;

import java.util.List;
import java.util.stream.Collectors;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.talkwiki.common.AppException;
import com.talkwiki.common.Errors;
import com.talkwiki.common.LoginUser;
import com.talkwiki.common.TxRetry;
import com.talkwiki.room.RoomService;

@Controller
public class WikiController {

    private static final java.time.format.DateTimeFormatter MSG_TIME =
            java.time.format.DateTimeFormatter.ofPattern("M/d HH:mm");

    private final WikiService wikiService;
    private final RoomService roomService;
    private final TxRetry retry;

    public WikiController(WikiService wikiService, RoomService roomService, TxRetry retry) {
        this.wikiService = wikiService;
        this.roomService = roomService;
        this.retry = retry;
    }

    /** 새 문서 화면. 검색 결과에서 고른 메시지를 근거로 미리 채운다. */
    @GetMapping("/rooms/{roomId}/pages/new")
    public String newPage(@PathVariable long roomId,
                          @RequestParam(required = false) List<Long> sourceMessageIds,
                          HttpSession session, Model model) {
        LoginUser me = LoginUser.from(session);
        List<WikiRepository.SourceRow> sources = wikiService.previewMessages(roomId, me.userId(), sourceMessageIds);
        model.addAttribute("me", me);
        model.addAttribute("roomId", roomId);
        model.addAttribute("roomName", roomService.roomName(roomId));
        model.addAttribute("sources", sources);
        model.addAttribute("title", "");
        model.addAttribute("visibility", Visibility.ROOM.name());
        model.addAttribute("content", sources.stream()
                .map(s -> "> [" + s.sentAt().format(MSG_TIME) + " " + s.senderName() + "] " + s.content())
                .collect(Collectors.joining("\n")));
        model.addAttribute("visibilities", Visibility.values());
        return "page-new";
    }

    @PostMapping("/rooms/{roomId}/pages")
    public String create(@PathVariable long roomId, @RequestParam String title, @RequestParam String content,
                         @RequestParam String visibility,
                         @RequestParam(required = false) List<Long> sourceMessageIds,
                         HttpSession session, Model model, RedirectAttributes ra, HttpServletResponse res) {
        LoginUser me = LoginUser.from(session);
        try {
            Visibility v = Visibility.parse(visibility);
            long pageId = retry.run(() -> wikiService.createPage(roomId, me.userId(), title, content, v, sourceMessageIds));
            ra.addFlashAttribute("notice", "문서를 만들었습니다. (버전 1)");
            return "redirect:/pages/" + pageId;
        } catch (AppException e) {
            res.setStatus(e.status().value());
            model.addAttribute("error", e.getMessage());
            model.addAttribute("me", me);
            model.addAttribute("roomId", roomId);
            model.addAttribute("roomName", roomService.roomName(roomId));
            model.addAttribute("sources", sourceMessageIds == null ? List.of()
                    : wikiService.previewMessages(roomId, me.userId(), sourceMessageIds));
            model.addAttribute("rawSourceIds", sourceMessageIds);
            model.addAttribute("title", title);
            model.addAttribute("content", content);
            model.addAttribute("visibility", visibility);
            model.addAttribute("visibilities", Visibility.values());
            return "page-new";
        }
    }

    @GetMapping("/pages/{pageId}")
    public String view(@PathVariable long pageId, HttpSession session, Model model) {
        LoginUser me = LoginUser.from(session);
        WikiRepository.PageView page = wikiService.getPage(pageId, me.userId());
        model.addAttribute("me", me);
        model.addAttribute("page", page);
        model.addAttribute("sources", wikiService.sources(pageId));
        model.addAttribute("visibilities", Visibility.values());
        return "page";
    }

    @GetMapping("/pages/{pageId}/edit")
    public String editForm(@PathVariable long pageId, HttpSession session, Model model) {
        LoginUser me = LoginUser.from(session);
        WikiRepository.PageView page = wikiService.getPage(pageId, me.userId());
        model.addAttribute("me", me);
        model.addAttribute("page", page);
        model.addAttribute("content", page.content());
        model.addAttribute("expectedVersion", page.version());
        return "page-edit";
    }

    /** FUNC-08. 충돌이면 409와 함께 최신 내용과 내가 쓴 내용을 나란히 보여 준다(SC-02). */
    @PostMapping("/pages/{pageId}/edit")
    public String save(@PathVariable long pageId, @RequestParam int expectedVersion, @RequestParam String content,
                       @RequestParam(required = false) String summary,
                       HttpSession session, Model model, RedirectAttributes ra, HttpServletResponse res) {
        LoginUser me = LoginUser.from(session);
        try {
            int v = retry.run(() -> wikiService.updatePage(pageId, me.userId(), expectedVersion, content, summary));
            ra.addFlashAttribute("notice", "저장했습니다. (버전 " + v + ")");
            return "redirect:/pages/" + pageId;
        } catch (Errors.VersionConflictException e) {
            WikiRepository.PageView latest = wikiService.getPage(pageId, me.userId());
            res.setStatus(409);
            model.addAttribute("me", me);
            model.addAttribute("page", latest);
            model.addAttribute("error", e.getMessage());
            model.addAttribute("myDraft", content);
            model.addAttribute("content", content);
            model.addAttribute("summary", summary);
            model.addAttribute("expectedVersion", latest.version());
            return "page-edit";
        }
    }

    @GetMapping("/pages/{pageId}/revisions")
    public String revisions(@PathVariable long pageId, HttpSession session, Model model) {
        LoginUser me = LoginUser.from(session);
        model.addAttribute("me", me);
        model.addAttribute("page", wikiService.getPage(pageId, me.userId()));
        model.addAttribute("revisions", wikiService.listRevisions(pageId, me.userId()));
        return "revisions";
    }

    @PostMapping("/pages/{pageId}/visibility")
    public String changeVisibility(@PathVariable long pageId, @RequestParam String visibility,
                                   HttpSession session, RedirectAttributes ra) {
        LoginUser me = LoginUser.from(session);
        wikiService.getPage(pageId, me.userId());
        Visibility v = Visibility.parse(visibility);
        wikiService.changeVisibility(pageId, me.userId(), v);
        ra.addFlashAttribute("notice", "공개 범위를 '" + v.label() + "'(으)로 바꿨습니다.");
        return "redirect:/pages/" + pageId;
    }
}
