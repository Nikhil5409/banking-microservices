CREATE TABLE notifications (
    id                    BIGINT       NOT NULL AUTO_INCREMENT,
    reference             VARCHAR(36)  NOT NULL,
    event_id              VARCHAR(36)  NOT NULL,
    user_id               BIGINT       NOT NULL,
    type                  VARCHAR(30)  NOT NULL,
    title                 VARCHAR(100) NOT NULL,
    message               VARCHAR(500) NOT NULL,
    transaction_reference VARCHAR(36)  NOT NULL,
    occurred_at           DATETIME(6)  NOT NULL,
    read_at               DATETIME(6),
    CONSTRAINT pk_notifications PRIMARY KEY (id),
    CONSTRAINT uk_notifications_reference UNIQUE (reference),
    -- Kafka may deliver an event more than once; a user is told about it only once.
    CONSTRAINT uk_notifications_event_user UNIQUE (event_id, user_id)
);

CREATE INDEX ix_notifications_user ON notifications (user_id, occurred_at);
