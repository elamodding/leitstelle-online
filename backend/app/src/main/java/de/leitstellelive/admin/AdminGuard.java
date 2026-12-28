package de.leitstellelive.admin;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.users.Role;
import de.leitstellelive.users.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.util.Collections;
import java.util.List;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Prüft vor jedem Aufruf unter /api/v1/admin Rolle, zweiten Faktor und das mit {@link Requires} verlangte Recht. */
@Configuration
class AdminGuard implements WebMvcConfigurer, HandlerInterceptor {

    private final AdminAccess access;
    private final AdminDevices devices;

    AdminGuard(AdminAccess access, AdminDevices devices) {
        this.devices = devices;
        this.access = access;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/v1/admin/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof SessionUser user) || !user.role().isStaff()) {
            throw ApiException.notFound("Nicht gefunden.");
        }
        if (!(handler instanceof HandlerMethod method) || method.getBeanType() == AdminSessionController.class) {
            return true;
        }
        HttpSession session = request.getSession(false);
        if (!devices.verified(session) && !devices.recognise(user, request)) {
            throw new ApiException(HttpStatus.PRECONDITION_REQUIRED, "Bitte bestätige zuerst den zweiten Faktor.");
        }
        Requires requires = AnnotatedElementUtils.findMergedAnnotation(method.getMethod(), Requires.class);
        if (requires == null) {
            requires = AnnotatedElementUtils.findMergedAnnotation(method.getBeanType(), Requires.class);
        }
        if (user.role() != Role.OWNER && (requires == null
                || !requires.team() && Collections.disjoint(access.permissions(user.role()), List.of(requires.value())))) {
            throw ApiException.forbidden("Dafür fehlt dir das Recht.");
        }
        return true;
    }
}
