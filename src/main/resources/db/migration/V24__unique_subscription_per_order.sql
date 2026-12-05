-- One subscription per order: a second concurrent fulfillment must fail instead of granting extra days.
ALTER TABLE user_subscriptions
    ADD CONSTRAINT uq_user_subscriptions_order_id UNIQUE (order_id);
