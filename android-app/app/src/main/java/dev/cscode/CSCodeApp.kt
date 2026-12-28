package dev.cscode

import android.app.Application
import android.content.ComponentCallbacks2
import dev.cscode.core.EditorCoreDriver
import dev.cscode.core.NativeEditorCoreDriver
import dev.cscode.core.WamrRuntimeBridge
import dev.cscode.data.DraftStore
import dev.cscode.data.ExtensionManager
import dev.cscode.data.PreferencesStore
import dev.cscode.data.WorkspaceRepository

class CSCodeApp : Application() {
    lateinit var coreDriver: EditorCoreDriver
        private set
    lateinit var prefsStore: PreferencesStore
        private set
    lateinit var workspaceRepo: WorkspaceRepository
        private set
    lateinit var extensionManager: ExtensionManager
        private set
    lateinit var draftStore: DraftStore
        private set

    override fun onCreate() {
        super.onCreate()
        coreDriver = NativeEditorCoreDriver()
        prefsStore = PreferencesStore(this)
        workspaceRepo = WorkspaceRepository(this, coreDriver)
        extensionManager = ExtensionManager(this, coreDriver)
        draftStore = DraftStore(this)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            WamrRuntimeBridge.evictAll()
        }
    }
}
