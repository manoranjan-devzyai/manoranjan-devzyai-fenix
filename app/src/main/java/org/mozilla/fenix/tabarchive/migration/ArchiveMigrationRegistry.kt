/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabarchive.migration

import android.database.SQLException
import android.database.sqlite.SQLiteDatabase
import android.os.SystemClock
import org.mozilla.fenix.tabarchive.TabArchiveStorage

/** One ordered step in the schema history of the tab archive database. */
interface ArchiveMigration {

    /** The schema version a database sits at once this step has been applied. */
    val targetVersion: ArchiveSchemaVersion

    /** Applies the step to an open database that is exactly one version behind. */
    fun apply(db: SQLiteDatabase)
}

/**
 * The ordered set of migrations this build knows how to apply.
 *
 * The registry does not read the schema version itself; callers pass the
 * version they found on disk and the registry applies every step between that
 * version and the target, oldest first, reporting each step to
 * [ArchiveMigrationTelemetry].
 */
class ArchiveMigrationRegistry(
    private val migrations: List<ArchiveMigration> = DEFAULT_MIGRATIONS,
    private val telemetry: ArchiveMigrationTelemetry = ArchiveMigrationTelemetry(),
) {

    /** The steps needed to move a database from [from] up to [to], oldest first. */
    fun pendingMigrations(
        from: ArchiveSchemaVersion,
        to: ArchiveSchemaVersion = ArchiveSchemaVersion.CURRENT,
    ): List<ArchiveMigration> =
        migrations
            .filter { it.targetVersion > from && it.targetVersion <= to }
            .sortedBy { it.targetVersion.value }

    /**
     * Applies every pending migration in order and returns one outcome per
     * step that was attempted. A failing step ends the run, leaving the
     * database at the last version that migrated cleanly rather than pushing
     * it through steps that assume the failed one succeeded.
     *
     * Performs blocking database work and must be called from a worker thread.
     */
    fun migrate(
        db: SQLiteDatabase,
        from: ArchiveSchemaVersion,
        to: ArchiveSchemaVersion = ArchiveSchemaVersion.CURRENT,
    ): List<MigrationStepOutcome> {
        val outcomes = mutableListOf<MigrationStepOutcome>()
        for (migration in pendingMigrations(from, to)) {
            val startedAt = SystemClock.elapsedRealtime()
            val failureKind = try {
                migration.apply(db)
                null
            } catch (e: SQLException) {
                e.javaClass.simpleName
            }
            val outcome = MigrationStepOutcome(
                version = migration.targetVersion,
                succeeded = failureKind == null,
                durationMs = SystemClock.elapsedRealtime() - startedAt,
                failureKind = failureKind,
            )
            telemetry.record(outcome)
            outcomes.add(outcome)
            if (!outcome.succeeded) {
                break
            }
        }
        telemetry.flush()
        return outcomes
    }

    /** Brings the database behind [storage] up to the version this build expects. */
    fun migrate(storage: TabArchiveStorage, from: ArchiveSchemaVersion): List<MigrationStepOutcome> =
        migrate(storage.writableDatabase, from, ArchiveSchemaVersion.CURRENT)

    companion object {
        private val DEFAULT_MIGRATIONS = listOf(ArchiveSchemaMigration())
    }
}
