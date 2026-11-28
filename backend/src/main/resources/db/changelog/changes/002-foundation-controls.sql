--liquibase formatted sql

--changeset zimesfield:002-permission-catalog
CREATE TABLE permission_catalog (
    permission_code varchar(120) PRIMARY KEY,
    description varchar(500) NOT NULL,
    risk_class varchar(24) NOT NULL CHECK (risk_class IN ('STANDARD', 'SENSITIVE', 'FINANCIAL', 'EXPORT', 'PAYROLL')),
    scope_kind varchar(24) NOT NULL CHECK (scope_kind IN ('TENANT', 'ORGANISATION', 'SELF', 'FIELD')),
    role_assignable boolean NOT NULL DEFAULT false,
    active boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by varchar(26),
    updated_by varchar(26)
);

--changeset zimesfield:003-role-permission-policy
CREATE TABLE role_permission (
    role varchar(32) NOT NULL CHECK (role IN ('TENANT_OWNER', 'TENANT_ADMIN', 'HR_MANAGER', 'PAYROLL_MANAGER', 'EMPLOYEE')),
    permission_code varchar(120) NOT NULL REFERENCES permission_catalog(permission_code) ON DELETE RESTRICT,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by varchar(26),
    PRIMARY KEY (role, permission_code)
);

--changeset zimesfield:003a-role-permission-assignability-function splitStatements:false
CREATE FUNCTION reject_non_assignable_role_permission() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    permission_can_be_role_assigned boolean;
BEGIN
    SELECT role_assignable INTO permission_can_be_role_assigned
    FROM permission_catalog
    WHERE permission_code = NEW.permission_code AND active = true;
    IF permission_can_be_role_assigned IS DISTINCT FROM true THEN
        RAISE EXCEPTION 'Permission % is inactive or cannot be assigned through a role', NEW.permission_code USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;

--changeset zimesfield:003b-role-permission-assignability-trigger
CREATE TRIGGER trg_role_permission_assignable
BEFORE INSERT OR UPDATE OF permission_code ON role_permission
FOR EACH ROW EXECUTE FUNCTION reject_non_assignable_role_permission();

--changeset zimesfield:004-membership-permission-projection
CREATE TABLE membership_permission_grant (
    grant_id varchar(26) PRIMARY KEY CHECK (grant_id ~ '^[0-7][0-9A-HJKMNP-TV-Z]{25}$'),
    membership_id varchar(26) NOT NULL,
    tenant_id varchar(26) NOT NULL,
    permission_code varchar(120) NOT NULL REFERENCES permission_catalog(permission_code) ON DELETE RESTRICT,
    scope_kind varchar(24) NOT NULL CHECK (scope_kind IN ('TENANT', 'ORGANISATION', 'SELF', 'FIELD')),
    scope_id varchar(128) NOT NULL,
    purpose_code varchar(80) NOT NULL,
    requested_by_identity_id varchar(26) NOT NULL REFERENCES user_identity(identity_id) ON DELETE RESTRICT,
    approved_by_identity_id varchar(26) NOT NULL REFERENCES user_identity(identity_id) ON DELETE RESTRICT,
    granted_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    valid_until timestamptz NOT NULL,
    CONSTRAINT fk_permission_grant_membership_tenant FOREIGN KEY (membership_id, tenant_id)
        REFERENCES tenant_membership(membership_id, tenant_id) ON DELETE RESTRICT,
    CONSTRAINT ck_permission_grant_two_person CHECK (requested_by_identity_id <> approved_by_identity_id),
    CONSTRAINT ck_permission_grant_expiry CHECK (valid_until > granted_at),
    CONSTRAINT uq_membership_permission_scope UNIQUE (membership_id, permission_code, scope_kind, scope_id)
);
CREATE INDEX ix_permission_grant_membership_expiry ON membership_permission_grant (tenant_id, membership_id, valid_until);

--changeset zimesfield:005-membership-role-audit
CREATE TABLE membership_role_audit (
    event_id varchar(26) PRIMARY KEY CHECK (event_id ~ '^[0-7][0-9A-HJKMNP-TV-Z]{25}$'),
    membership_id varchar(26) NOT NULL,
    tenant_id varchar(26) NOT NULL,
    role varchar(32) NOT NULL CHECK (role IN ('TENANT_OWNER', 'TENANT_ADMIN', 'HR_MANAGER', 'PAYROLL_MANAGER', 'EMPLOYEE')),
    action varchar(16) NOT NULL CHECK (action IN ('GRANTED', 'REVOKED')),
    actor_issuer varchar(512) NOT NULL,
    actor_subject varchar(255) NOT NULL,
    occurred_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    request_id varchar(128) NOT NULL,
    CONSTRAINT fk_membership_role_audit_membership_tenant FOREIGN KEY (membership_id, tenant_id)
        REFERENCES tenant_membership(membership_id, tenant_id) ON DELETE RESTRICT
);
CREATE INDEX ix_membership_role_audit_tenant_membership_time ON membership_role_audit (tenant_id, membership_id, occurred_at);

--changeset zimesfield:006-membership-state-audit
CREATE TABLE membership_audit (
    event_id varchar(26) PRIMARY KEY CHECK (event_id ~ '^[0-7][0-9A-HJKMNP-TV-Z]{25}$'),
    membership_id varchar(26) NOT NULL,
    tenant_id varchar(26) NOT NULL,
    action varchar(16) NOT NULL CHECK (action IN ('ACTIVATED', 'SUSPENDED', 'REVOKED', 'REACTIVATED')),
    actor_issuer varchar(512) NOT NULL,
    actor_subject varchar(255) NOT NULL,
    reason_code varchar(80) NOT NULL,
    occurred_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    request_id varchar(128) NOT NULL,
    CONSTRAINT fk_membership_audit_membership_tenant FOREIGN KEY (membership_id, tenant_id)
        REFERENCES tenant_membership(membership_id, tenant_id) ON DELETE RESTRICT
);
CREATE INDEX ix_membership_audit_tenant_membership_time ON membership_audit (tenant_id, membership_id, occurred_at);

--changeset zimesfield:007-membership-permission-audit
CREATE TABLE membership_permission_audit (
    event_id varchar(26) PRIMARY KEY CHECK (event_id ~ '^[0-7][0-9A-HJKMNP-TV-Z]{25}$'),
    membership_id varchar(26) NOT NULL,
    tenant_id varchar(26) NOT NULL,
    permission_code varchar(120) NOT NULL REFERENCES permission_catalog(permission_code) ON DELETE RESTRICT,
    scope_kind varchar(24) NOT NULL CHECK (scope_kind IN ('TENANT', 'ORGANISATION', 'SELF', 'FIELD')),
    scope_id varchar(128) NOT NULL,
    action varchar(16) NOT NULL CHECK (action IN ('GRANTED', 'REVOKED', 'EXPIRED')),
    actor_issuer varchar(512) NOT NULL,
    actor_subject varchar(255) NOT NULL,
    approver_issuer varchar(512),
    approver_subject varchar(255),
    reason_code varchar(80) NOT NULL,
    occurred_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    request_id varchar(128) NOT NULL,
    CONSTRAINT fk_permission_audit_membership_tenant FOREIGN KEY (membership_id, tenant_id)
        REFERENCES tenant_membership(membership_id, tenant_id) ON DELETE RESTRICT
);
CREATE INDEX ix_permission_audit_tenant_membership_time ON membership_permission_audit (tenant_id, membership_id, occurred_at);

--changeset zimesfield:008-tenant-owner-invitation
CREATE TABLE tenant_owner_invitation (
    invitation_id varchar(26) PRIMARY KEY CHECK (invitation_id ~ '^[0-7][0-9A-HJKMNP-TV-Z]{25}$'),
    tenant_id varchar(26) NOT NULL REFERENCES tenant(tenant_id) ON DELETE RESTRICT,
    intended_issuer varchar(512) NOT NULL,
    intended_subject varchar(255) NOT NULL,
    token_hash bytea NOT NULL UNIQUE,
    status varchar(20) NOT NULL CHECK (status IN ('PENDING', 'REDEEMED', 'REVOKED', 'EXPIRED')),
    expires_at timestamptz NOT NULL,
    requested_by_issuer varchar(512) NOT NULL,
    requested_by_subject varchar(255) NOT NULL,
    approved_by_issuer varchar(512) NOT NULL,
    approved_by_subject varchar(255) NOT NULL,
    request_reference varchar(128) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    redeemed_at timestamptz,
    CONSTRAINT ck_bootstrap_approver_differs CHECK ((requested_by_issuer, requested_by_subject) <> (approved_by_issuer, approved_by_subject))
);
CREATE INDEX ix_owner_invitation_tenant_status_expiry ON tenant_owner_invitation (tenant_id, status, expires_at);

--changeset zimesfield:009-tenant-bootstrap-audit
CREATE TABLE tenant_bootstrap_audit (
    event_id varchar(26) PRIMARY KEY CHECK (event_id ~ '^[0-7][0-9A-HJKMNP-TV-Z]{25}$'),
    tenant_id varchar(26) NOT NULL REFERENCES tenant(tenant_id) ON DELETE RESTRICT,
    invitation_id varchar(26) REFERENCES tenant_owner_invitation(invitation_id) ON DELETE RESTRICT,
    action varchar(24) NOT NULL CHECK (action IN ('REQUESTED', 'APPROVED', 'INVITED', 'REDEEMED', 'REJECTED')),
    actor_issuer varchar(512) NOT NULL,
    actor_subject varchar(255) NOT NULL,
    intended_issuer varchar(512) NOT NULL,
    intended_subject varchar(255) NOT NULL,
    request_reference varchar(128) NOT NULL,
    occurred_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    request_id varchar(128) NOT NULL
);
CREATE INDEX ix_tenant_bootstrap_audit_tenant_time ON tenant_bootstrap_audit (tenant_id, occurred_at);

--changeset zimesfield:010a-updated-at-function splitStatements:false
CREATE FUNCTION set_people_updated_at() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    NEW.updated_at := statement_timestamp();
    RETURN NEW;
END;
$$;

--changeset zimesfield:010b-updated-at-triggers
CREATE TRIGGER trg_user_identity_updated_at BEFORE UPDATE ON user_identity FOR EACH ROW EXECUTE FUNCTION set_people_updated_at();
CREATE TRIGGER trg_tenant_updated_at BEFORE UPDATE ON tenant FOR EACH ROW EXECUTE FUNCTION set_people_updated_at();
CREATE TRIGGER trg_organisation_updated_at BEFORE UPDATE ON organisation FOR EACH ROW EXECUTE FUNCTION set_people_updated_at();
CREATE TRIGGER trg_tenant_membership_updated_at BEFORE UPDATE ON tenant_membership FOR EACH ROW EXECUTE FUNCTION set_people_updated_at();
CREATE TRIGGER trg_permission_catalog_updated_at BEFORE UPDATE ON permission_catalog FOR EACH ROW EXECUTE FUNCTION set_people_updated_at();
CREATE TRIGGER trg_tenant_owner_invitation_updated_at BEFORE UPDATE ON tenant_owner_invitation FOR EACH ROW EXECUTE FUNCTION set_people_updated_at();

--changeset zimesfield:011-foundation-runtime-privileges
REVOKE ALL ON membership_role_audit, membership_audit, membership_permission_audit, tenant_bootstrap_audit FROM PUBLIC;
REVOKE UPDATE, DELETE ON membership_role_audit, membership_audit, membership_permission_audit, tenant_bootstrap_audit FROM people_app_runtime;
GRANT SELECT, INSERT ON membership_role_audit, membership_audit TO people_app_runtime;
GRANT SELECT ON membership_permission_audit, tenant_bootstrap_audit TO people_app_runtime;
REVOKE ALL ON permission_catalog, role_permission, membership_permission_grant, tenant_owner_invitation FROM PUBLIC;
REVOKE INSERT, UPDATE, DELETE ON permission_catalog, role_permission, membership_permission_grant, tenant_owner_invitation FROM people_app_runtime;
GRANT SELECT ON permission_catalog, role_permission, membership_permission_grant TO people_app_runtime;
REVOKE ALL ON user_identity, tenant, organisation, tenant_membership, membership_role FROM PUBLIC;
GRANT SELECT ON user_identity, tenant, organisation, tenant_membership, membership_role TO people_app_runtime;
