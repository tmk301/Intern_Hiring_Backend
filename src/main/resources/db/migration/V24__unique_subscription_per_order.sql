-- One subscription per order: remove any pre-existing duplicates before adding the unique constraint.
DELETE FROM user_subscriptions a
USING user_subscriptions b
WHERE a.order_id = b.order_id
  AND a.id > b.id;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'uq_user_subscriptions_order_id'
    ) THEN
        ALTER TABLE user_subscriptions
            ADD CONSTRAINT uq_user_subscriptions_order_id UNIQUE (order_id);
    END IF;
END $$;
