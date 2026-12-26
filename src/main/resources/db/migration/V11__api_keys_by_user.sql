-- api_keys exists since V1 and is used from here on. Keys are listed and counted by their owner.
CREATE INDEX idx_api_keys_user_id ON api_keys (user_id);
