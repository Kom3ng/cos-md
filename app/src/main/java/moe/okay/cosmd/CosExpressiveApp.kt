package moe.okay.cosmd

import android.app.Application
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Application class binding to XposedService for RemotePreferences and dynamic scope control.
 */
class CosExpressiveApp : Application() {

    @Volatile
    var xposedService: XposedService? = null
        private set

    private val serviceListeners = CopyOnWriteArraySet<(XposedService?) -> Unit>()

    override fun onCreate() {
        super.onCreate()
        XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
            override fun onServiceBind(service: XposedService) {
                xposedService = service
                serviceListeners.forEach { it(service) }
            }

            override fun onServiceDied(service: XposedService) {
                if (xposedService === service) {
                    xposedService = null
                    serviceListeners.forEach { it(null) }
                }
            }
        })
    }

    fun addServiceObserver(listener: (XposedService?) -> Unit) {
        serviceListeners.add(listener)
        listener(xposedService)
    }

    fun removeServiceObserver(listener: (XposedService?) -> Unit) {
        serviceListeners.remove(listener)
    }
}
