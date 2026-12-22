package de.leitstellelive.users;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Begrenzt Aktionen und Abfragen pro Spieler (Schutz vor Bots und Fehlern im Client). */
@Configuration
class WebConfig implements WebMvcConfigurer {

    private final RateLimiter limiter;

    WebConfig(RateLimiter limiter) {
        this.limiter = limiter;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                Authentication auth = SecurityContextHolder.getContext().getAuthentication();
                if (auth != null && auth.getPrincipal() instanceof SessionUser user) {
                    boolean read = request.getMethod().equals("GET");
                    limiter.check((read ? "read:" : "write:") + user.id(), read ? 100 : 40, Duration.ofSeconds(10));
                }
                return true;
            }
        }).addPathPatterns("/api/v1/**");
    }
}
