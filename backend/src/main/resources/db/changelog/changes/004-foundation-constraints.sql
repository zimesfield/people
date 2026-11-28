--liquibase formatted sql

--changeset zimesfield:014-foundation-status-and-delete-constraints
ALTER TABLE tenant
    ADD CONSTRAINT ck_tenant_status
    CHECK (status IN ('ACTIVE', 'SUSPENDED', 'PENDING_OWNER'));

ALTER TABLE organisation
    ADD CONSTRAINT ck_organisation_status
    CHECK (status IN ('ACTIVE', 'SUSPENDED', 'CLOSED'));

ALTER TABLE tenant_membership
    ADD CONSTRAINT ck_tenant_membership_status
    CHECK (status IN ('ACTIVE', 'SUSPENDED', 'REVOKED'));

ALTER TABLE membership_role DROP CONSTRAINT fk_membership_role_membership_tenant;
ALTER TABLE membership_role
    ADD CONSTRAINT fk_membership_role_membership_tenant
    FOREIGN KEY (membership_id, tenant_id)
    REFERENCES tenant_membership (membership_id, tenant_id)
    ON DELETE RESTRICT;
