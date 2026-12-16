-- Allow direct messages to embed a shared feed post preview card.
ALTER TABLE social.messages
    ADD COLUMN shared_post_id bigint REFERENCES social.posts(id) ON DELETE SET NULL;

CREATE INDEX messages_shared_post ON social.messages(shared_post_id);
