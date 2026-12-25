-- V33: Contract phase: history is now stored in order_status_history.
-- Drop the legacy log table after transforming its data.

DROP TABLE order_status_log;
