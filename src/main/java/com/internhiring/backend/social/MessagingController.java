package com.internhiring.backend.social;

import com.internhiring.backend.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/messaging")
class MessagingController {
    private final DirectMessages messages;
    private final SocialMediaService media;

    @GetMapping("/conversations")
    List<DirectMessages.Thread> inbox(@AuthenticationPrincipal AuthenticatedUser user) {
        return messages.inbox(user.getId());
    }

    @PostMapping("/conversations/{id}")
    DirectMessages.Thread open(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id) {
        return messages.open(user.getId(), id);
    }

    @DeleteMapping("/conversations/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteConversation(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id) {
        messages.deleteConversation(user.getId(), id);
    }

    @PutMapping("/conversations/{id}/archive")
    DirectMessages.Thread archive(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable long id,
            @RequestBody DirectMessages.ToggleArchive input) {
        return messages.setArchived(user.getId(), id, input.archived());
    }

    @PutMapping("/conversations/{id}/mute")
    DirectMessages.Thread mute(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable long id,
            @RequestBody DirectMessages.ToggleMute input) {
        return messages.setMuted(user.getId(), id, input.muted());
    }

    @PutMapping("/conversations/{id}/pin")
    DirectMessages.Thread pin(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable long id,
            @RequestBody DirectMessages.TogglePin input) {
        return messages.setPinned(user.getId(), id, input.pinned());
    }

    @PutMapping("/conversations/{id}/read-state")
    DirectMessages.Thread readState(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable long id,
            @RequestBody DirectMessages.ToggleReadState input) {
        return messages.setReadState(user.getId(), id, input.unread());
    }

    @PostMapping(value = "/media", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    SocialMediaService.UploadedMedia uploadMedia(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam("file") MultipartFile file,
            @RequestParam("kind") String kind) {
        return media.uploadMessageMedia(user.getId(), file, kind);
    }

    @GetMapping("/conversations/{id}/messages")
    List<DirectMessages.Message> history(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable long id,
            @RequestParam(required = false) Long before,
            @RequestParam(required = false) Long after) {
        return messages.history(user.getId(), id, before, after);
    }

    @PostMapping("/conversations/{id}/messages")
    DirectMessages.Message send(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable long id,
            @RequestBody DirectMessages.Incoming input) {
        return messages.send(user.getId(), id, input);
    }

    @PutMapping("/conversations/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void read(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable long id,
            @RequestBody DirectMessages.Read input) {
        messages.read(user.getId(), id, input.messageId());
    }

    @PutMapping("/messages/{id}/like")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void likeMessage(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id) {
        messages.likeMessage(user.getId(), id, true);
    }

    @DeleteMapping("/messages/{id}/like")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unlikeMessage(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id) {
        messages.likeMessage(user.getId(), id, false);
    }
}
