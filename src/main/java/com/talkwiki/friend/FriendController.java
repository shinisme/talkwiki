package com.talkwiki.friend;

import jakarta.servlet.http.HttpSession;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.talkwiki.common.AppException;
import com.talkwiki.common.LoginUser;
import com.talkwiki.user.UserRepository;

@Controller
public class FriendController {

    private final FriendService friendService;

    public FriendController(FriendService friendService) {
        this.friendService = friendService;
    }

    @GetMapping("/friends")
    public String list(HttpSession session, Model model) {
        LoginUser me = LoginUser.from(session);
        model.addAttribute("me", me);
        model.addAttribute("friends", friendService.myFriends(me.userId()));
        return "friends";
    }

    @PostMapping("/friends/request")
    public String request(@RequestParam String loginId, HttpSession session, RedirectAttributes ra) {
        try {
            UserRepository.UserRow target = friendService.findUser(loginId);
            friendService.requestFriend(LoginUser.from(session).userId(), target.userId());
            ra.addFlashAttribute("notice", target.displayName() + "님에게 친구 요청을 보냈습니다.");
        } catch (AppException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/friends";
    }

    @PostMapping("/friends/{requesterId}/accept")
    public String accept(@PathVariable long requesterId, HttpSession session, RedirectAttributes ra) {
        try {
            friendService.acceptFriend(LoginUser.from(session).userId(), requesterId);
            ra.addFlashAttribute("notice", "친구가 되었습니다.");
        } catch (AppException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/friends";
    }
}
