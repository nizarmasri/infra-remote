package app.infra.remote

import android.app.Application

class InfraApp : Application() {
    /** Created on first access (the first activity onCreate), not at process start. */
    val services: Services by lazy { Services.create(this) }
}
