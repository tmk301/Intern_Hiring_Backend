package com.internhiring.backend.social;

import com.internhiring.backend.entity.Role;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.security.AuthenticatedUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SocialAccessTests {

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private static AuthenticatedUser authUser(long id, Role role) {
        User user = new User();
        user.setId(id);
        user.setEmail("u" + id + "@example.test");
        user.setRole(role);
        return new AuthenticatedUser(user);
    }

    private static void authenticate(AuthenticatedUser user) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities()));
    }

    @Test
    void pilotAllowsListedMemberAndModeratorsButBlocksOtherMembers() {
        SocialAccess access = new SocialAccess(true, "10, 20");
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/social/reports");
        MockHttpServletResponse res = new MockHttpServletResponse();

        authenticate(authUser(10L, Role.CANDIDATE));
        assertThat(access.preHandle(req, res, new Object())).isTrue();

        authenticate(authUser(99L, Role.CANDIDATE));
        assertThatThrownBy(() -> access.preHandle(req, res, new Object()))
                .isInstanceOf(AccessDeniedException.class);

        authenticate(authUser(30L, Role.MODERATOR));
        assertThat(access.preHandle(req, res, new Object())).isTrue();

        authenticate(authUser(31L, Role.ADMIN));
        assertThat(access.preHandle(req, res, new Object())).isTrue();
    }

    @Test
    void disabledBlocksEveryoneIncludingAdmins() {
        SocialAccess access = new SocialAccess(false, "");
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/social/posts");
        MockHttpServletResponse res = new MockHttpServletResponse();

        authenticate(authUser(1L, Role.ADMIN));
        assertThatThrownBy(() -> access.preHandle(req, res, new Object()))
                .isInstanceOf(AccessDeniedException.class);
    }
}
