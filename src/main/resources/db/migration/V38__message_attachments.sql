-- Allow each direct message to carry at most one optional image or file attachment (max 2MB).
ALTER TABLE social.messages
    ADD COLUMN attachment_kind varchar(12)
        CHECK (attachment_kind IS NULL OR attachment_kind IN ('IMAGE', 'FILE'));

ALTER TABLE social.messages
    ADD COLUMN attachment_url varchar(2000);

ALTER TABLE social.messages
    ADD COLUMN attachment_name varchar(255);

ALTER TABLE social.messages
    ADD COLUMN attachment_content_type varchar(150);

ALTER TABLE social.messages
    ADD COLUMN attachment_size_bytes bigint
        CHECK (attachment_size_bytes IS NULL OR (attachment_size_bytes > 0 AND attachment_size_bytes <= 2097152));
