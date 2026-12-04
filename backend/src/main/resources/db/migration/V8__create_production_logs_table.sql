-- Production log owned by the `crophistory` bounded context. A farm gets an
-- empty log initialized when its FarmRegistered event is consumed off the
-- broker; crop/production entries will hang off it in a later milestone.
--
-- `farm_id` is the primary key, which doubles as the idempotency key: the
-- consumer inserts with ON CONFLICT (farm_id) DO NOTHING, so the at-least-once
-- redelivery of the same event can never create a second log for one farm.
--
-- Deliberately no foreign key to `farms`: crophistory is a separate context
-- that only learns about a farm through the event contract (its id + user id),
-- never by reaching into the farms tables. Keeping them decoupled is what lets
-- this context be extracted into its own service/database later (Milestone 11)
-- without rewriting the relationship.
CREATE TABLE production_logs (
    farm_id uuid NOT NULL,
    user_id uuid NOT NULL,
    initialized_at timestamptz NOT NULL,
    CONSTRAINT production_logs_pk PRIMARY KEY (farm_id)
);
