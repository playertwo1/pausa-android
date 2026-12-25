package com.pausa.android

import android.app.Application

/**
 * Classe [Application] do Pausa. Inicializa o contêiner manual e agenda a limpeza
 * de exclusões pendentes / áudios expirados antes de qualquer nova captura (AC08).
 */
class PausaApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.runStartupMaintenance()
    }
}
