-- Owner of the receiving account, so they can be told about money they receive.
ALTER TABLE transactions ADD COLUMN to_owner_id BIGINT NULL;

-- Events waiting to be published to Kafka. Written in the same database
-- transaction as the status change they describe.
CREATE TABLE outbox_events (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    event_id     VARCHAR(36)  NOT NULL,
    message_key  VARCHAR(64)  NOT NULL,
    payload      VARCHAR(4000) NOT NULL,
    created_at   DATETIME(6)  NOT NULL,
    published_at DATETIME(6),
    CONSTRAINT pk_outbox_events PRIMARY KEY (id),
    CONSTRAINT uk_outbox_events_event_id UNIQUE (event_id)
);

CREATE INDEX ix_outbox_events_unpublished ON outbox_events (published_at, id);
