-- Keep the column name for compatibility. Old path-style objects have bare UUID keys.
UPDATE app.events
SET cover_url = regexp_replace(cover_url, '^https?://[^/]+/[^/]+/', '')
WHERE cover_url ~ '^https?://[^/]+/[^/]+/.+';
