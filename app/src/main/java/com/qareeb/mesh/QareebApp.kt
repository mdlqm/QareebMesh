package com.qareeb.mesh

import android.app.Application
import com.qareeb.mesh.audio.PttAudioEngine
import com.qareeb.mesh.crypto.IdentityStore
import com.qareeb.mesh.data.MeshRepository
import com.qareeb.mesh.data.QareebDatabase

class QareebApp : Application() {
    lateinit var database: QareebDatabase
        private set
    lateinit var identityStore: IdentityStore
        private set
    lateinit var audioEngine: PttAudioEngine
        private set
    lateinit var meshRepository: MeshRepository
        private set

    override fun onCreate() {
        super.onCreate()
        database = QareebDatabase.build(this)
        identityStore = IdentityStore(this)
        audioEngine = PttAudioEngine(this)
        meshRepository = MeshRepository(
            context = this,
            database = database,
            identityStore = identityStore,
            audioEngine = audioEngine
        )
    }
}
