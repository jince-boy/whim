CREATE INDEX idx_app_release_department ON app_release (dept_id, deleted, id);
CREATE INDEX idx_app_release_creator ON app_release (create_by, deleted, id);
