--liquibase formatted sql

--changeset zimesfield:015-people-employment-foundation
CREATE TABLE person (
    person_id varchar(26) PRIMARY KEY,
    tenant_id varchar(26) NOT NULL,
    first_name varchar(100) NOT NULL CHECK (length(btrim(first_name)) > 0),
    last_name varchar(100) NOT NULL CHECK (length(btrim(last_name)) > 0),
    work_email varchar(254),
    work_phone varchar(16) CHECK (work_phone IS NULL OR work_phone ~ '^\+[0-9]{8,15}$'),
    status varchar(16) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'INACTIVE')),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    created_by_issuer varchar(512) NOT NULL,
    created_by_subject varchar(255) NOT NULL,
    CONSTRAINT uq_person_id_tenant UNIQUE (person_id, tenant_id),
    CONSTRAINT fk_person_tenant FOREIGN KEY (tenant_id) REFERENCES tenant(tenant_id) ON DELETE RESTRICT
);
CREATE INDEX ix_person_tenant_name ON person (tenant_id, last_name, first_name, person_id);

CREATE TABLE employment (
    employment_id varchar(26) PRIMARY KEY,
    tenant_id varchar(26) NOT NULL,
    person_id varchar(26) NOT NULL,
    organisation_id varchar(26) NOT NULL,
    start_date date NOT NULL,
    end_date date,
    status varchar(16) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'ENDED')),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    created_by_issuer varchar(512) NOT NULL,
    created_by_subject varchar(255) NOT NULL,
    CONSTRAINT ck_employment_date_order CHECK (end_date IS NULL OR end_date >= start_date),
    CONSTRAINT ck_employment_status_end_date CHECK (
        (status = 'ACTIVE' AND end_date IS NULL) OR (status = 'ENDED' AND end_date IS NOT NULL)
    ),
    CONSTRAINT uq_employment_id_tenant UNIQUE (employment_id, tenant_id),
    CONSTRAINT fk_employment_person_tenant FOREIGN KEY (person_id, tenant_id)
        REFERENCES person(person_id, tenant_id) ON DELETE RESTRICT,
    CONSTRAINT fk_employment_organisation_tenant FOREIGN KEY (organisation_id, tenant_id)
        REFERENCES organisation(organisation_id, tenant_id) ON DELETE RESTRICT
);
CREATE UNIQUE INDEX uq_employment_one_active_per_person_tenant
    ON employment (tenant_id, person_id) WHERE status = 'ACTIVE';
CREATE INDEX ix_employment_tenant_person ON employment (tenant_id, person_id, start_date DESC);
CREATE INDEX ix_employment_tenant_organisation ON employment (tenant_id, organisation_id, start_date DESC);

CREATE TABLE person_audit (
    event_id varchar(26) PRIMARY KEY,
    tenant_id varchar(26) NOT NULL,
    person_id varchar(26) NOT NULL,
    action varchar(16) NOT NULL CHECK (action = 'CREATED'),
    actor_issuer varchar(512) NOT NULL,
    actor_subject varchar(255) NOT NULL,
    occurred_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    request_id varchar(26) NOT NULL,
    CONSTRAINT fk_person_audit_tenant FOREIGN KEY (tenant_id) REFERENCES tenant(tenant_id) ON DELETE RESTRICT,
    CONSTRAINT fk_person_audit_person_tenant FOREIGN KEY (person_id, tenant_id)
        REFERENCES person(person_id, tenant_id) ON DELETE RESTRICT
);
CREATE INDEX ix_person_audit_tenant_person_time ON person_audit (tenant_id, person_id, occurred_at);

CREATE TABLE employment_audit (
    event_id varchar(26) PRIMARY KEY,
    tenant_id varchar(26) NOT NULL,
    employment_id varchar(26) NOT NULL,
    action varchar(16) NOT NULL CHECK (action = 'CREATED'),
    actor_issuer varchar(512) NOT NULL,
    actor_subject varchar(255) NOT NULL,
    occurred_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    request_id varchar(26) NOT NULL,
    CONSTRAINT fk_employment_audit_tenant FOREIGN KEY (tenant_id) REFERENCES tenant(tenant_id) ON DELETE RESTRICT,
    CONSTRAINT fk_employment_audit_employment_tenant FOREIGN KEY (employment_id, tenant_id)
        REFERENCES employment(employment_id, tenant_id) ON DELETE RESTRICT
);
CREATE INDEX ix_employment_audit_tenant_employment_time ON employment_audit (tenant_id, employment_id, occurred_at);

INSERT INTO permission_catalog (permission_code, description, risk_class, scope_kind, role_assignable)
VALUES ('employee.read.basic', 'Read basic person and employment records', 'STANDARD', 'TENANT', true),
       ('employment.manage', 'Create employment relationships', 'STANDARD', 'TENANT', true),
       ('person.create', 'Create tenant-local person records', 'STANDARD', 'TENANT', true);

INSERT INTO role_permission (role, permission_code)
VALUES ('TENANT_OWNER', 'employee.read.basic'),
       ('TENANT_ADMIN', 'employee.read.basic'),
       ('HR_MANAGER', 'employee.read.basic'),
       ('TENANT_OWNER', 'employment.manage'),
       ('TENANT_ADMIN', 'employment.manage'),
       ('HR_MANAGER', 'employment.manage'),
       ('HR_MANAGER', 'person.create');

REVOKE ALL ON person, employment, person_audit, employment_audit FROM PUBLIC;
GRANT SELECT, INSERT ON person, employment TO people_app_runtime;
GRANT SELECT, INSERT ON person_audit, employment_audit TO people_app_runtime;
REVOKE UPDATE, DELETE ON person, employment, person_audit, employment_audit FROM people_app_runtime;
