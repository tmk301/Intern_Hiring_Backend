package com.internhiring.backend.social;

import com.internhiring.backend.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import java.util.*;
import org.springframework.core.io.support.ResourceRegion;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/social")
class SocialController {
    private final SocialAccess access;
    private final NetworkDirectory directory;
    private final NetworkFeed feed;
    private final SocialMediaService media;
    private final SocialModeration moderation;

    @GetMapping("/access")
    Map<String,Boolean> access(@AuthenticationPrincipal AuthenticatedUser user) {
        return Map.of("enabled",access.allowed(user));
    }

    @GetMapping("/profiles")
    List<NetworkDirectory.Profile> profiles(@AuthenticationPrincipal AuthenticatedUser user, @RequestParam(defaultValue="") String search, @RequestParam(defaultValue="all") String filter, @RequestParam(required=false) Long before) {
        return directory.people(user.getId(),filter,search,before);
    }

    @GetMapping("/profiles/counts")
    NetworkDirectory.ProfileCounts profileCounts(@AuthenticationPrincipal AuthenticatedUser user) {
        return directory.counts(user.getId());
    }

    @GetMapping("/profiles/page")
    NetworkDirectory.ProfilePage profilesPage(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue="") String search, @RequestParam(defaultValue="all") String filter,
            @RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="10") int size) {
        return directory.peoplePage(user.getId(), filter, search, page, size);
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

    @GetMapping("/posts/{id}/history")
    List<NetworkFeed.PostRevision> postHistory(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id) {
        return feed.history(user.getId(), id);
    }

    @PostMapping(value = "/media", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    SocialMediaService.UploadedMedia uploadMedia(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam("file") MultipartFile file,
            @RequestParam("kind") String kind) {
        return media.upload(user.getId(), file, kind);
    }

    @GetMapping("/media/{storedKey}")
    ResponseEntity<ResourceRegion> getMedia(
            @PathVariable String storedKey,
            @RequestHeader HttpHeaders headers) {
        return media.serveLocal(storedKey, headers);
    }

    @GetMapping("/draft")
    ResponseEntity<NetworkFeed.SavedDraft> getDraft(@AuthenticationPrincipal AuthenticatedUser user) {
        return feed.getDraft(user.getId())
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PutMapping("/draft")
    NetworkFeed.SavedDraft saveDraft(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestBody NetworkFeed.PostInput input) {
        return feed.saveDraft(user.getId(), input);
    }

    @DeleteMapping("/draft")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteDraft(@AuthenticationPrincipal AuthenticatedUser user) {
        feed.deleteDraft(user.getId());
    }

    @PostMapping("/posts")
    NetworkFeed.Post create(@AuthenticationPrincipal AuthenticatedUser user, @RequestBody NetworkFeed.PostInput input) {
        return feed.create(user.getId(), input);
    }

    @PutMapping("/posts/{id}")
    NetworkFeed.Post edit(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id, @RequestBody NetworkFeed.PostInput input) {
        return feed.edit(user.getId(), id, input);
    }

    @PostMapping("/posts/{id}/publish-now")
    NetworkFeed.Post publishNow(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id) {
        return feed.publishNow(user.getId(), id);
    }

    @PostMapping("/posts/{id}/share")
    NetworkFeed.Post share(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable long id,
            @RequestBody(required = false) NetworkFeed.ShareInput input) {
        return feed.share(
                user.getId(),
                id,
                input != null ? input : new NetworkFeed.ShareInput("", "PUBLIC", "EVERYONE"));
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

    @PutMapping("/posts/{id}/save")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void savePost(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id) {
        feed.savePost(user.getId(), id, true);
    }

    @DeleteMapping("/posts/{id}/save")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unsavePost(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id) {
        feed.savePost(user.getId(), id, false);
    }

    @GetMapping("/posts/{id}/comments")
    List<NetworkFeed.Comment> comments(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id, @RequestParam(required=false) Long before) {
        return feed.comments(user.getId(),id,before);
    }

    @PostMapping("/posts/{id}/comments")
    NetworkFeed.Comment comment(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id, @RequestBody NetworkFeed.CommentInput input) {
        return feed.comment(user.getId(),id,input);
    }

    @PutMapping("/comments/{id}/like")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void likeComment(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id) {
        feed.likeComment(user.getId(), id, true);
    }

    @DeleteMapping("/comments/{id}/like")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unlikeComment(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id) {
        feed.likeComment(user.getId(), id, false);
    }

    @PostMapping("/reports")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void report(@AuthenticationPrincipal AuthenticatedUser user, @RequestBody SocialModeration.NewReport input) {
        moderation.report(user.getId(),input);
    }

    @PreAuthorize("hasAnyRole('ADMIN','MODERATOR')")
    @GetMapping("/reports/stats")
    SocialModeration.ReportStats reportStats() {
        return moderation.stats();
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
