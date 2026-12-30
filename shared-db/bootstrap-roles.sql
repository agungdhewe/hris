-- ============================================================================
-- Bootstrap Roles, Schemas & Hardening — PostgreSQL 18 (HRIS)
-- File     : shared-db/bootstrap-roles.sql
-- Catatan  : Tanpa hardcode password. Jalankan via psql dengan variabel:
--            psql -h localhost -U postgres -d dev-hris -v ON_ERROR_STOP=1 \
--              -v db_name=dev-hris \
--              -v hrms_app_password='...' \
--              -v ess_app_password='...' \
--              -v hrms_migrator_password='...' \
--              -v ess_migrator_password='...' \
--              -f shared-db/bootstrap-roles.sql
-- ============================================================================

-- 1. Extension & Schema
CREATE EXTENSION IF NOT EXISTS btree_gist SCHEMA public;
CREATE SCHEMA IF NOT EXISTS hrms;
CREATE SCHEMA IF NOT EXISTS ess;

-- Hardening default schema public
REVOKE ALL ON SCHEMA public FROM PUBLIC;

-- 2. Database Settings
ALTER DATABASE :"db_name" SET timezone = 'UTC';

-- 3. Roles (NON-SUPERUSER & NOBYPASSRLS)
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'hrms_migrator') THEN
        CREATE ROLE hrms_migrator LOGIN NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'ess_migrator') THEN
        CREATE ROLE ess_migrator LOGIN NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'hrms_app') THEN
        CREATE ROLE hrms_app LOGIN NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'ess_app') THEN
        CREATE ROLE ess_app LOGIN NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE;
    END IF;
END
$$;

ALTER ROLE hrms_migrator WITH PASSWORD :'hrms_migrator_password' NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE;
ALTER ROLE ess_migrator  WITH PASSWORD :'ess_migrator_password'  NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE;
ALTER ROLE hrms_app      WITH PASSWORD :'hrms_app_password'      NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE;
ALTER ROLE ess_app       WITH PASSWORD :'ess_app_password'       NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE;

-- Default search_path per role
ALTER ROLE hrms_migrator SET search_path TO hrms, public;
ALTER ROLE hrms_app      SET search_path TO hrms, public;
ALTER ROLE ess_migrator  SET search_path TO ess;
ALTER ROLE ess_app       SET search_path TO ess;

-- 4. Isolasi Schema & Hak Akses Least-Privilege
REVOKE ALL ON SCHEMA hrms FROM PUBLIC;
REVOKE ALL ON SCHEMA ess  FROM PUBLIC;

-- Akses minimal ke public hanya untuk operator btree_gist pada role hrms
GRANT USAGE ON SCHEMA public TO hrms_migrator, hrms_app;

-- Migrator roles (memiliki hak CREATE & ownership di schema masing-masing)
GRANT USAGE, CREATE ON SCHEMA hrms TO hrms_migrator;
GRANT USAGE, CREATE ON SCHEMA ess  TO ess_migrator;
ALTER SCHEMA hrms OWNER TO hrms_migrator;
ALTER SCHEMA ess  OWNER TO ess_migrator;

-- Pindahkan ownership objek eksisting di schema hrms -> hrms_migrator dan ess -> ess_migrator
DO $$
DECLARE
    r RECORD;
BEGIN
    FOR r IN SELECT tablename FROM pg_tables WHERE schemaname = 'hrms' LOOP
        EXECUTE format('ALTER TABLE hrms.%I OWNER TO hrms_migrator', r.tablename);
    END LOOP;
    FOR r IN SELECT sequencename FROM pg_sequences WHERE schemaname = 'hrms' LOOP
        EXECUTE format('ALTER SEQUENCE hrms.%I OWNER TO hrms_migrator', r.sequencename);
    END LOOP;
    FOR r IN SELECT viewname FROM pg_views WHERE schemaname = 'hrms' LOOP
        EXECUTE format('ALTER VIEW hrms.%I OWNER TO hrms_migrator', r.viewname);
    END LOOP;
    FOR r IN SELECT p.oid::regprocedure AS proc_sig
             FROM pg_proc p
             JOIN pg_namespace n ON n.oid = p.pronamespace
             WHERE n.nspname = 'hrms' LOOP
        EXECUTE format('ALTER FUNCTION %s OWNER TO hrms_migrator', r.proc_sig);
    END LOOP;

    FOR r IN SELECT tablename FROM pg_tables WHERE schemaname = 'ess' LOOP
        EXECUTE format('ALTER TABLE ess.%I OWNER TO ess_migrator', r.tablename);
    END LOOP;
    FOR r IN SELECT sequencename FROM pg_sequences WHERE schemaname = 'ess' LOOP
        EXECUTE format('ALTER SEQUENCE ess.%I OWNER TO ess_migrator', r.sequencename);
    END LOOP;
    FOR r IN SELECT viewname FROM pg_views WHERE schemaname = 'ess' LOOP
        EXECUTE format('ALTER VIEW ess.%I OWNER TO ess_migrator', r.viewname);
    END LOOP;
    FOR r IN SELECT p.oid::regprocedure AS proc_sig
             FROM pg_proc p
             JOIN pg_namespace n ON n.oid = p.pronamespace
             WHERE n.nspname = 'ess' LOOP
        EXECUTE format('ALTER FUNCTION %s OWNER TO ess_migrator', r.proc_sig);
    END LOOP;
END
$$;

-- Runtime role: hrms_app (hanya schema hrms, tanpa DDL)
GRANT USAGE ON SCHEMA hrms TO hrms_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA hrms TO hrms_app;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA hrms TO hrms_app;

-- Khusus hrms.audit_log: append-only (INSERT & SELECT saja)
REVOKE ALL ON TABLE hrms.audit_log FROM hrms_app;
GRANT INSERT, SELECT ON TABLE hrms.audit_log TO hrms_app;

-- Default privileges untuk objek masa depan yang dibuat oleh postgres atau hrms_migrator
ALTER DEFAULT PRIVILEGES FOR ROLE postgres IN SCHEMA hrms
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO hrms_app;
ALTER DEFAULT PRIVILEGES FOR ROLE postgres IN SCHEMA hrms
    GRANT USAGE, SELECT ON SEQUENCES TO hrms_app;
ALTER DEFAULT PRIVILEGES FOR ROLE hrms_migrator IN SCHEMA hrms
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO hrms_app;
ALTER DEFAULT PRIVILEGES FOR ROLE hrms_migrator IN SCHEMA hrms
    GRANT USAGE, SELECT ON SEQUENCES TO hrms_app;

-- Runtime role: ess_app (hanya schema ess, tanpa DDL)
GRANT USAGE ON SCHEMA ess TO ess_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA ess TO ess_app;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA ess TO ess_app;

-- Default privileges untuk objek masa depan yang dibuat oleh postgres atau ess_migrator
ALTER DEFAULT PRIVILEGES FOR ROLE postgres IN SCHEMA ess
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO ess_app;
ALTER DEFAULT PRIVILEGES FOR ROLE postgres IN SCHEMA ess
    GRANT USAGE, SELECT ON SEQUENCES TO ess_app;
ALTER DEFAULT PRIVILEGES FOR ROLE ess_migrator IN SCHEMA ess
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO ess_app;
ALTER DEFAULT PRIVILEGES FOR ROLE ess_migrator IN SCHEMA ess
    GRANT USAGE, SELECT ON SEQUENCES TO ess_app;
