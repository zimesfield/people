--liquibase formatted sql

--changeset zimesfield:012-role-audit-approver
ALTER TABLE membership_role_audit
    ADD COLUMN approved_by_issuer varchar(512),
    ADD COLUMN approved_by_subject varchar(255);
ALTER TABLE membership_role_audit
    ADD CONSTRAINT ck_membership_role_audit_approval_pair
    CHECK ((approved_by_issuer IS NULL) = (approved_by_subject IS NULL));

--changeset zimesfield:013-role-projection-mutation
GRANT INSERT, DELETE ON membership_role TO people_app_runtime;
