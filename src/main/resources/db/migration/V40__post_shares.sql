-- Allow users to share/repost visible feed posts to their own timeline.
ALTER TABLE social.posts
    ADD COLUMN shared_post_id bigint REFERENCES social.posts(id) ON DELETE SET NULL;

ALTER TABLE social.posts
    ADD COLUMN has_shared_post boolean NOT NULL DEFAULT false;

CREATE INDEX posts_shared_post ON social.posts(shared_post_id);
