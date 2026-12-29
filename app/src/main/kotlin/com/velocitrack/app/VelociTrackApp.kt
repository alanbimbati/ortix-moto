package com.velocitrack.app

import android.app.Application
import com.velocitrack.app.cartella.CartellaDati
import com.velocitrack.app.data.VelociTrackDatabase
import com.velocitrack.app.location.LocationRepository
import com.velocitrack.app.recording.RideController
import com.velocitrack.app.sensor.SensorSettings
import com.velocitrack.app.widget.UltimoGiroWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Process-lifetime singletons (the ride must outlive any single screen). */
class AppContainer(app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val database = VelociTrackDatabase.get(app)
    val sessionDao = database.sessionDao()
    val sensorSettings = SensorSettings(app)
    val locationRepository = LocationRepository(app)
    val cartella = CartellaDati(app, sessionDao, scope, dopoUnione = { UltimoGiroWidget.aggiorna(app) })
    val ride = RideController(app, scope, sessionDao, locationRepository, dopoSalvataggio = {
        UltimoGiroWidget.aggiorna(app)
        cartella.sincronizza()
    })
}

/** Il nome della classe resta quello della 0.1.0. */
class VelociTrackApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
