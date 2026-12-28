package dev.cscode

import android.app.Application
import dev.cscode.core.EditorCoreDriver
import dev.cscode.core.NativeEditorCoreDriver
import dev.cscode.data.PreferencesStore
import dev.cscode.data.WorkspaceRepository

class CSCodeApp : Application() {
    lateinit var coreDriver: EditorCoreDriver
        private set
    lateinit var prefsStore: PreferencesStore
        private set
    lateinit var workspaceRepo: WorkspaceRepository
        private set

    override fun onCreate() {
        super.onCreate()
        coreDriver = NativeEditorCoreDriver()
        prefsStore = PreferencesStore(this)
        workspaceRepo = WorkspaceRepository(this, coreDriver)
    }
}
