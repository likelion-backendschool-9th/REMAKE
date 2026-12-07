CREATE TABLE account_ban_refunds (
    order_id        varchar(64) PRIMARY KEY,
    user_id         bigint NOT NULL REFERENCES users(id),
    amount          bigint NOT NULL CHECK (amount > 0),
    subscribed_days bigint NOT NULL,
    created_at      timestamp NOT NULL,
    next_attempt_at timestamp,
    attempts        integer NOT NULL DEFAULT 0,
    claim_id        uuid
);

-- next_attempt_at이 NULL이면 운영자가 토스 결제 상태를 대사해야 한다.
CREATE INDEX idx_account_ban_refunds_due ON account_ban_refunds (next_attempt_at, order_id)
    WHERE next_attempt_at IS NOT NULL;
