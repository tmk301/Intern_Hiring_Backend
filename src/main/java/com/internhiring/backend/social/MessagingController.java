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
        return messages.open(user.getId(),id);
    }

    @PostMapping(value = "/media", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    SocialMediaService.UploadedMedia uploadMedia(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam("file") MultipartFile file,
            @RequestParam("kind") String kind) {
        return media.uploadMessageMedia(user.getId(), file, kind);
    }

    @GetMapping("/conversations/{id}/messages")
    List<DirectMessages.Message> history(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id, @RequestParam(required=false) Long before, @RequestParam(required=false) Long after) {
        return messages.history(user.getId(),id,before,after);
    }

    @PostMapping("/conversations/{id}/messages")
    DirectMessages.Message send(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id, @RequestBody DirectMessages.Incoming input) {
        return messages.send(user.getId(),id,input);
    }

    @PutMapping("/conversations/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void read(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id, @RequestBody DirectMessages.Read input) {
        messages.read(user.getId(),id,input.messageId());
    }
}
