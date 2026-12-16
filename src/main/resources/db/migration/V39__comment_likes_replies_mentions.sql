-- Support threaded comment replies, comment likes, and verified connection mentions.
ALTER TABLE social.comments
    ADD COLUMN parent_id bigint REFERENCES social.comments(id) ON DELETE CASCADE;

CREATE INDEX comments_post_parent ON social.comments(post_id, parent_id, id);

CREATE TABLE social.comment_likes (
    comment_id bigint NOT NULL REFERENCES social.comments(id) ON DELETE CASCADE,
    author_id bigint NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    created_at timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (comment_id, author_id)
);

CREATE TABLE social.comment_mentions (
    comment_id bigint NOT NULL REFERENCES social.comments(id) ON DELETE CASCADE,
    mentioned_user_id bigint NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    PRIMARY KEY (comment_id, mentioned_user_id)
);
CREATE INDEX comment_mentions_user ON social.comment_mentions(mentioned_user_id, comment_id);
