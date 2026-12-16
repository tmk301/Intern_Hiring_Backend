-- Support user online/offline last-seen presence, per-user conversation states
-- (archive, mute, pin, mark unread, delete/clear), and message likes.
CREATE TABLE social.user_presence (
    user_id bigint PRIMARY KEY REFERENCES public.users(id) ON DELETE CASCADE,
    last_seen_at timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE social.conversation_states (
    conversation_id bigint NOT NULL REFERENCES social.conversations(id) ON DELETE CASCADE,
    user_id bigint NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    archived boolean NOT NULL DEFAULT false,
    muted boolean NOT NULL DEFAULT false,
    pinned_at timestamp,
    marked_unread boolean NOT NULL DEFAULT false,
    deleted boolean NOT NULL DEFAULT false,
    cleared_before_id bigint NOT NULL DEFAULT 0,
    PRIMARY KEY (conversation_id, user_id)
);

CREATE INDEX conversation_states_user ON social.conversation_states(user_id, deleted, archived, pinned_at);

CREATE TABLE social.message_likes (
    message_id bigint NOT NULL REFERENCES social.messages(id) ON DELETE CASCADE,
    user_id bigint NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    created_at timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (message_id, user_id)
);

CREATE INDEX message_likes_msg ON social.message_likes(message_id);
