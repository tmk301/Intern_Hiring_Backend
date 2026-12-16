-- Social activity belongs directly to the account, including activity created before this migration.
ALTER TABLE social.connections DROP CONSTRAINT connections_low_id_fkey;
ALTER TABLE social.connections ADD CONSTRAINT connections_low_id_fkey
    FOREIGN KEY (low_id) REFERENCES public.users(id) ON DELETE CASCADE;
ALTER TABLE social.connections DROP CONSTRAINT connections_high_id_fkey;
ALTER TABLE social.connections ADD CONSTRAINT connections_high_id_fkey
    FOREIGN KEY (high_id) REFERENCES public.users(id) ON DELETE CASCADE;

ALTER TABLE social.blocks DROP CONSTRAINT blocks_actor_id_fkey;
ALTER TABLE social.blocks ADD CONSTRAINT blocks_actor_id_fkey
    FOREIGN KEY (actor_id) REFERENCES public.users(id) ON DELETE CASCADE;
ALTER TABLE social.blocks DROP CONSTRAINT blocks_target_id_fkey;
ALTER TABLE social.blocks ADD CONSTRAINT blocks_target_id_fkey
    FOREIGN KEY (target_id) REFERENCES public.users(id) ON DELETE CASCADE;

ALTER TABLE social.posts DROP CONSTRAINT posts_author_id_fkey;
ALTER TABLE social.posts ADD CONSTRAINT posts_author_id_fkey
    FOREIGN KEY (author_id) REFERENCES public.users(id) ON DELETE CASCADE;

ALTER TABLE social.likes DROP CONSTRAINT likes_author_id_fkey;
ALTER TABLE social.likes ADD CONSTRAINT likes_author_id_fkey
    FOREIGN KEY (author_id) REFERENCES public.users(id) ON DELETE CASCADE;

ALTER TABLE social.comments DROP CONSTRAINT comments_author_id_fkey;
ALTER TABLE social.comments ADD CONSTRAINT comments_author_id_fkey
    FOREIGN KEY (author_id) REFERENCES public.users(id) ON DELETE CASCADE;

ALTER TABLE social.conversations DROP CONSTRAINT conversations_low_id_fkey;
ALTER TABLE social.conversations ADD CONSTRAINT conversations_low_id_fkey
    FOREIGN KEY (low_id) REFERENCES public.users(id) ON DELETE CASCADE;
ALTER TABLE social.conversations DROP CONSTRAINT conversations_high_id_fkey;
ALTER TABLE social.conversations ADD CONSTRAINT conversations_high_id_fkey
    FOREIGN KEY (high_id) REFERENCES public.users(id) ON DELETE CASCADE;

ALTER TABLE social.messages DROP CONSTRAINT messages_sender_id_fkey;
ALTER TABLE social.messages ADD CONSTRAINT messages_sender_id_fkey
    FOREIGN KEY (sender_id) REFERENCES public.users(id) ON DELETE CASCADE;

-- Preserve existing user-entered text without creating new profile rows.
ALTER TABLE social.profiles RENAME TO legacy_profile_fields;
