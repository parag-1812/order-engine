-- ============================================================
-- V3: make the optimistic-lock column on inventory non-null.
--
-- Rows inserted by plain SQL (seed scripts, or rows that existed before the
-- @Version field was added) had version = NULL. Hibernate cannot increment a
-- null version, so reserving stock from such a row failed with a 500. Backfill
-- them to 0 and give the column a default so every future row is lockable.
-- ============================================================

update inventory set version = 0 where version is null;
alter table inventory alter column version set default 0;
alter table inventory alter column version set not null;
