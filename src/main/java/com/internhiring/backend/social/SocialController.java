package com.internhiring.backend.social;

import com.internhiring.backend.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/social")
class SocialController {
    private final SocialAccess access;
    private final NetworkDirectory directory;
    private final NetworkFeed feed;
    private final SocialModeration moderation;

    record Text(String body) {}

    @GetMapping("/access")
    Map<String,Boolean> access(@AuthenticationPrincipal AuthenticatedUser user) {
        return Map.of("enabled",access.allowed(user));
    }

    @GetMapping("/me")
    NetworkDirectory.Profile me(@AuthenticationPrincipal AuthenticatedUser user) {
        return directory.profile(user.getId(),user.getId());
    }

    @GetMapping("/profiles")
    List<NetworkDirectory.Profile> profiles(@AuthenticationPrincipal AuthenticatedUser user, @RequestParam(defaultValue="") String search, @RequestParam(defaultValue="all") String filter, @RequestParam(required=false) Long before) {
        return directory.people(user.getId(),filter,search,before);
    }

    @GetMapping("/profiles/{id}")
    NetworkDirectory.Profile profile(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id) {
        return directory.profile(user.getId(),id);
    }

    @PutMapping("/connections/{id}/{action:invite|accept}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void connect(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id, @PathVariable String action) {
        directory.connection(user.getId(),id,action);
    }

    @DeleteMapping("/connections/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void disconnect(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id) {
        directory.connection(user.getId(),id,"remove");
    }

    @PutMapping("/blocks/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void block(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id) {
        directory.block(user.getId(),id,true);
    }

    @DeleteMapping("/blocks/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unblock(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id) {
        directory.block(user.getId(),id,false);
    }

    @GetMapping("/blocks")
    List<NetworkDirectory.Blocked> blocked(@AuthenticationPrincipal AuthenticatedUser user) {
        return directory.blocked(user.getId());
    }

    @GetMapping("/posts")
    List<NetworkFeed.Post> posts(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue="discover") String scope,
            @RequestParam(required=false) Long before,
            @RequestParam(defaultValue="") String search,
            @RequestParam(required=false) Long authorId) {
        return feed.posts(user.getId(), scope, before, search, authorId);
    }

    @GetMapping("/posts/{id}")
    NetworkFeed.Post post(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id) {
        return feed.post(user.getId(),id);
    }

    @PostMapping("/posts")
    NetworkFeed.Post create(@AuthenticationPrincipal AuthenticatedUser user, @RequestBody NetworkFeed.Draft input) {
        return feed.create(user.getId(),input);
    }

    @PutMapping("/posts/{id}")
    NetworkFeed.Post edit(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id, @RequestBody Text input) {
        return feed.edit(user.getId(),id,input.body());
    }

    @DeleteMapping("/posts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id) {
        feed.delete(user.getId(),id);
    }

    @PutMapping("/posts/{id}/like")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void like(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id) {
        feed.like(user.getId(),id,true);
    }

    @DeleteMapping("/posts/{id}/like")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unlike(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id) {
        feed.like(user.getId(),id,false);
    }

    @GetMapping("/posts/{id}/comments")
    List<NetworkFeed.Comment> comments(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id, @RequestParam(required=false) Long before) {
        return feed.comments(user.getId(),id,before);
    }

    @PostMapping("/posts/{id}/comments")
    NetworkFeed.Comment comment(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id, @RequestBody Text input) {
        return feed.comment(user.getId(),id,input.body());
    }

    @PostMapping("/reports")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void report(@AuthenticationPrincipal AuthenticatedUser user, @RequestBody SocialModeration.NewReport input) {
        moderation.report(user.getId(),input);
    }

    @PreAuthorize("hasAnyRole('ADMIN','MODERATOR')")
    @GetMapping("/reports")
    List<SocialModeration.Report> reports(@AuthenticationPrincipal AuthenticatedUser user, @RequestParam(defaultValue="false") boolean reviewed, @RequestParam(required=false) Long before) {
        return moderation.list(reviewed,before);
    }

    @PreAuthorize("hasAnyRole('ADMIN','MODERATOR')")
    @PutMapping("/reports/{id}/{decision:hide|dismiss}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void review(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id, @PathVariable String decision) {
        moderation.review(user.getId(),id,decision.equals("hide"));
    }
}
