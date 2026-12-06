package com.atlasosint.app

import android.app.Application

/**
 * Owns process-wide resources that must survive Activity recreation.
 *
 * SQLiteOpenHelper is intentionally kept for the lifetime of the app process;
 * individual screens must not close a database that another screen may still use.
 */
class AtlasApplication : Application() {
    val evidenceStore: LocalEvidenceStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        LocalEvidenceStore(this)
    }
}
