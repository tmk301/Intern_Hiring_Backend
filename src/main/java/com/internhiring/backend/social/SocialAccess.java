package com.internhiring.backend.social;

import com.internhiring.backend.entity.Role;
import com.internhiring.backend.security.AuthenticatedUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.*;

@Component
class SocialAccess implements HandlerInterceptor, WebMvcConfigurer {
    private final boolean enabled;
    private final Set<Long> pilot;
    SocialAccess(@Value("${social.enabled:true}") boolean enabled, @Value("${social.pilot-user-ids:}") String ids) {
        this.enabled=enabled;
        this.pilot=new HashSet<>();
        for (String id : ids.split(",")) if (!id.isBlank()) pilot.add(Long.valueOf(id.strip()));
    }
    boolean allowed(long id) { return enabled && (pilot.isEmpty() || pilot.contains(id)); }

    boolean allowed(AuthenticatedUser user) {
        if (user == null || !enabled) return false;
        if (pilot.isEmpty() || pilot.contains(user.getId())) return true;
        return user.getRole() == Role.ADMIN || user.getRole() == Role.MODERATOR;
    }

    @Override public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/social/**","/api/messaging/**").excludePathPatterns("/api/social/access");
    }
    @Override public boolean preHandle(HttpServletRequest request,HttpServletResponse response,Object handler) {
        if (enabled && "GET".equalsIgnoreCase(request.getMethod()) && request.getRequestURI().startsWith("/api/social/media/")) {
            return true;
        }
        var auth=SecurityContextHolder.getContext().getAuthentication();
        if (auth==null || !(auth.getPrincipal() instanceof AuthenticatedUser user) || !allowed(user))
            throw NetworkStore.denied();
        return true;
    }
}
