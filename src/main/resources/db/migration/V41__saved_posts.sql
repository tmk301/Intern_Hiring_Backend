-- Allow users to save/bookmark visible posts and list them in their Saved tab.
CREATE TABLE social.saved_posts (
    post_id bigint NOT NULL REFERENCES social.posts(id) ON DELETE CASCADE,
    user_id bigint NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    saved_at timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, post_id)
);

CREATE INDEX saved_posts_user_time ON social.saved_posts(user_id, saved_at DESC, post_id DESC);
