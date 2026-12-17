package com.talkwiki.room;

import java.io.IOException;
import java.time.LocalDate;

import jakarta.servlet.http.HttpSession;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.talkwiki.common.AppException;
import com.talkwiki.common.LoginUser;
import com.talkwiki.common.TxRetry;
import com.talkwiki.imports.ImportService;
import com.talkwiki.search.SearchService;
import com.talkwiki.stats.StatsService;
import com.talkwiki.wiki.WikiService;

@Controller
public class RoomController {

    private final RoomService roomService;
    private final ImportService importService;
    private final SearchService searchService;
    private final WikiService wikiService;
    private final StatsService statsService;
    private final TxRetry retry;

    public RoomController(RoomService roomService, ImportService importService, SearchService searchService,
                          WikiService wikiService, StatsService statsService, TxRetry retry) {
        this.roomService = roomService;
        this.importService = importService;
        this.searchService = searchService;
        this.wikiService = wikiService;
        this.statsService = statsService;
        this.retry = retry;
    }

    @GetMapping("/rooms")
    public String myRooms(HttpSession session, Model model) {
        LoginUser me = LoginUser.from(session);
        model.addAttribute("me", me);
        model.addAttribute("rooms", roomService.myRooms(me.userId()));
        return "rooms";
    }

    @PostMapping("/rooms")
    public String create(@RequestParam String name, @RequestParam(required = false) String kakaoName,
                         HttpSession session, RedirectAttributes ra) {
        try {
            long roomId = roomService.createRoom(LoginUser.from(session).userId(), name, kakaoName);
            ra.addFlashAttribute("notice", "방을 만들었습니다.");
            return "redirect:/rooms/" + roomId;
        } catch (AppException e) {
            ra.addFlashAttribute("error", e.getMessage());
            return "redirect:/rooms";
        }
    }

    @PostMapping("/rooms/join")
    public String join(@RequestParam String inviteCode, @RequestParam(required = false) String kakaoName,
                       HttpSession session, RedirectAttributes ra) {
        try {
            long roomId = roomService.joinByInviteCode(LoginUser.from(session).userId(), inviteCode, kakaoName);
            ra.addFlashAttribute("notice", "방에 참여했습니다.");
            return "redirect:/rooms/" + roomId;
        } catch (AppException e) {
            ra.addFlashAttribute("error", e.getMessage());
            return "redirect:/rooms";
        }
    }

    /** 방 화면: 문서 목록(QRY-17) + 가져오기 + 메시지 검색(QRY-22). /rooms/{id}/messages도 같은 화면. */
    @GetMapping({"/rooms/{roomId}", "/rooms/{roomId}/messages"})
    public String room(@PathVariable long roomId,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @RequestParam(required = false) String q,
                       @RequestParam(required = false) String sort,
                       @RequestParam(defaultValue = "1") int page,
                       HttpSession session, Model model) {
        LoginUser me = LoginUser.from(session);
        RoomRepository.MemberRow member = roomService.requireMember(roomId, me.userId());
        model.addAttribute("me", me);
        model.addAttribute("roomId", roomId);
        model.addAttribute("roomName", roomService.roomName(roomId));
        model.addAttribute("member", member);
        model.addAttribute("pages", wikiService.listVisiblePages(roomId, me.userId()));
        model.addAttribute("jobs", importService.recentJobs(roomId));
        model.addAttribute("from", from);
        model.addAttribute("to", to);
        model.addAttribute("q", q);
        SearchService.Sort order = SearchService.Sort.parse(sort);
        model.addAttribute("sort", order);
        model.addAttribute("sorts", SearchService.Sort.values());
        boolean searched = from != null || to != null || (q != null && !q.isBlank());
        if (searched) {
            try {
                SearchService.SearchPage result = searchService.searchMessages(roomId, me.userId(), from, to, q, order, page);
                model.addAttribute("result", result);
                model.addAttribute("results", result.rows());
            } catch (AppException e) {
                model.addAttribute("error", e.getMessage());
            }
        }
        return "room";
    }

    @PostMapping("/rooms/{roomId}/imports")
    public String importChat(@PathVariable long roomId, @RequestParam("file") MultipartFile file,
                             HttpSession session, RedirectAttributes ra) throws IOException {
        long userId = LoginUser.from(session).userId();
        byte[] bytes = file.getBytes();
        try {
            int n = retry.run(() -> importService.importChat(roomId, userId, file.getOriginalFilename(), bytes));
            ra.addFlashAttribute("notice", String.format("메시지 %,d건을 가져왔습니다.", n));
        } catch (AppException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/rooms/" + roomId;
    }

    @GetMapping("/rooms/{roomId}/stats")
    public String stats(@PathVariable long roomId, HttpSession session, Model model) {
        LoginUser me = LoginUser.from(session);
        model.addAttribute("me", me);
        model.addAttribute("roomId", roomId);
        model.addAttribute("stats", statsService.roomStats(roomId, me.userId()));
        model.addAttribute("roomName", roomService.roomName(roomId));
        return "stats";
    }
}
