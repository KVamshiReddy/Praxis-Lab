-- Unseen (held-out) questions the agent abstained on as outside its companies (NOT_IN_AGENT_SCOPE) are left out of
-- the pass rate and counted on their own.
ALTER TABLE agent_run_item ADD COLUMN out_of_scope BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE agent_run ADD COLUMN out_of_scope_count INT NOT NULL DEFAULT 0;
