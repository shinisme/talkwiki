package com.talkwiki.user;

import jakarta.servlet.http.HttpSession;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.talkwiki.common.AppException;
import com.talkwiki.common.LoginUser;

@Controller
public class AuthController {

    private final UserService userService;

    public AuthController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping("/")
    public String home() {
        return "redirect:/rooms";
    }

    @GetMapping("/login")
    public String loginForm() {
        return "login";
    }

    @PostMapping("/login")
    public String login(@RequestParam String loginId, @RequestParam String password,
                        HttpSession session, Model model, RedirectAttributes ra) {
        try {
            LoginUser user = userService.login(loginId, password);
            session.setAttribute(LoginUser.SESSION_KEY, user);
            ra.addFlashAttribute("notice", user.displayName() + "님, 환영합니다.");
            return "redirect:/rooms";
        } catch (AppException e) {
            model.addAttribute("error", e.getMessage());
            model.addAttribute("loginId", loginId);
            return "login";
        }
    }

    @PostMapping("/logout")
    public String logout(HttpSession session) {
        session.invalidate();
        return "redirect:/login";
    }

    @GetMapping("/signup")
    public String signupForm() {
        return "signup";
    }

    @PostMapping("/signup")
    public String signup(@RequestParam String loginId, @RequestParam String password,
                         @RequestParam String displayName, Model model, RedirectAttributes ra) {
        try {
            userService.signUp(loginId, password, displayName);
            ra.addFlashAttribute("notice", "가입했습니다. 로그인해 주세요.");
            return "redirect:/login";
        } catch (AppException e) {
            model.addAttribute("error", e.getMessage());
            model.addAttribute("loginId", loginId);
            model.addAttribute("displayName", displayName);
            return "signup";
        }
    }
}
