### SQL / migrations checklist

- **Destructive migrations** — `DROP TABLE`/`DROP COLUMN`, a narrowing type change, or a `NOT NULL`
  added without a default or a backfill, applied in the same release as the code that still reads the
  old shape.
- **Missing index on a new foreign key** — a new FK column with no index. Deletes and joins on the
  parent table degrade, and in some engines the parent delete takes a full scan or a wide lock.
- **Locking on a large table** — an `ALTER TABLE` rewrite, a non-concurrent index build, or an
  unqualified `UPDATE`/`DELETE` on a table expected to be large, with no batching.
- **Non-reversible changes** — a migration with no down path, or one that destroys data a rollback
  would need.
- **Correctness** — an `UPDATE` or `DELETE` with no `WHERE`; a `WHERE` on a nullable column using
  `=` where `IS NULL` is meant; an implicit cross join.
- **Injection surface** — dynamic SQL assembled inside a function or procedure from an argument
  without quoting or parameterisation.
