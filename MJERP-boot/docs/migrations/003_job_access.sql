-- Apply after 001 and 002. A policy with zero assignments is an explicit revocation.
CREATE TABLE IF NOT EXISTS jsh_job_policy (
    tenant_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    revision BIGINT NOT NULL,
    updated_by BIGINT NOT NULL,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (tenant_id, user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS jsh_job_assignment (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    job_name VARCHAR(64) NOT NULL,
    scope_kind VARCHAR(12) NOT NULL,
    scope_id BIGINT NOT NULL,
    creator_scope VARCHAR(12) NOT NULL,
    rights_csv VARCHAR(128) NOT NULL,
    destination_ids TEXT NOT NULL,
    FOREIGN KEY (tenant_id,user_id) REFERENCES jsh_job_policy(tenant_id,user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS jsh_job_history (
    tenant_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    revision BIGINT NOT NULL,
    operator_id BIGINT NOT NULL,
    changed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    assignments TEXT NOT NULL,
    PRIMARY KEY (tenant_id,user_id,revision)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
