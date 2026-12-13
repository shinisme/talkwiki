package com.talkwiki.common;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** 로그인하지 않은 사용자는 /login, /signup, 정적 파일 외에는 접근할 수 없다. */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler) throws Exception {
                if (req.getSession(false) != null && LoginUser.from(req.getSession()) != null) {
                    return true;
                }
                res.sendRedirect("/login");
                return false;
            }
        }).excludePathPatterns("/login", "/signup", "/style.css", "/error", "/favicon.ico");
    }
}
